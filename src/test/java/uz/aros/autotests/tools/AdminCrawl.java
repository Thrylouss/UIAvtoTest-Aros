package uz.aros.autotests.tools;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.admin.AdminLoginPage;
import uz.aros.autotests.playwrightsupport.AdminSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * «Обходчик» админки — инструмент разработчика автотестов (в самих тестах не используется).
 *
 * <p>Входит в админку, сохраняет сессию в {@code target/auth/admin.json} (её потом понимает
 * {@link PageProbe} через {@code --state}) и по очереди открывает страницы из файла со списком путей.
 * Для каждой печатает «паспорт»: заголовки, кнопки, вкладки, колонки таблицы, число строк, поля фильтров,
 * а также ответы сервера с кодом ≥ 400 и ошибки консоли. По такому паспорту удобно писать Page Object'ы
 * и сразу видно сломанные страницы.
 *
 * <p>Запуск: <pre>mvn -q test-compile exec:java@admin-crawl -Dexec.args="routes.txt out.txt"</pre>
 * где {@code routes.txt} — по одному пути на строку ({@code /orders/orders-list}).
 */
public final class AdminCrawl {

    private AdminCrawl() {
    }

    /** JS, который собирает «паспорт» текущей страницы. */
    private static final String PASSPORT_JS = """
            () => {
              const vis = e => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0; };
              const txt = e => (e.innerText || e.textContent || '').replace(/\\s+/g, ' ').trim();
              const uniq = a => [...new Set(a.filter(Boolean))];
              const main = document.querySelector('main') || document.body;
              const q = s => [...main.querySelectorAll(s)].filter(vis);
              return JSON.stringify({
                title: document.title,
                headings: uniq(q('h1,h2,h3').map(txt)).slice(0, 12),
                buttons: uniq(q('button,[role=button]').map(e => txt(e) || ('[' + (e.getAttribute('aria-label') || e.getAttribute('role') || e.getAttribute('title') || 'icon') + ']'))).slice(0, 40),
                links: uniq(q('a').map(e => txt(e) + '→' + e.getAttribute('href'))).slice(0, 15),
                tabs: uniq(q('[role=tab]').map(txt)),
                columns: q('table thead th').map(txt),
                rows: q('table tbody tr').length,
                firstRow: q('table tbody tr').slice(0, 1).map(r => [...r.querySelectorAll('td')].map(txt).join(' | ')),
                inputs: q('input,textarea').map(e => (e.type || 'text') + ':' + (e.name || '') + ':' + (e.placeholder || '')).slice(0, 30),
                combos: uniq(q('[role=combobox]').map(txt)).slice(0, 30),
                labels: uniq(q('label').map(txt)).slice(0, 40),
                text: txt(main).slice(0, 700)
              });
            }
            """;

    /** JS, который собирает сообщения валидации и всплывающие уведомления (тосты). */
    private static final String MESSAGES_JS = """
            () => {
              const txt = e => (e.innerText || '').replace(/\\s+/g, ' ').trim();
              const sel = '[id$="form-item-message"], [role=alert], [data-sonner-toast], li[role=status], .text-destructive, .text-red-500, .text-red-600';
              return JSON.stringify([...new Set([...document.querySelectorAll(sel)].map(txt).filter(Boolean))].slice(0, 25));
            }
            """;

    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("Нужно два аргумента: файл со списком путей и файл для вывода");
        List<String> routes = Files.readAllLines(Path.of(args[0])).stream().map(String::strip)
                .filter(s -> !s.isEmpty() && !s.startsWith("#")).toList();
        StringBuilder out = new StringBuilder();
        Path state = Path.of("target", "auth", "admin.json");
        Files.createDirectories(state.getParent());

        try (Playwright pw = Playwright.create()) {
            Browser browser = pw.chromium().launch();
            Browser.NewContextOptions opts = new Browser.NewContextOptions().setLocale("ru-RU").setViewportSize(1440, 900);
            if (Files.exists(state) && !"true".equals(System.getProperty("relogin"))) opts.setStorageStatePath(state);
            BrowserContext ctx = browser.newContext(opts);
            ctx.setDefaultTimeout(15_000);
            ctx.addInitScript(AdminSession.LANG_INIT_SCRIPT);
            Page page = ctx.newPage();
            List<String> http = new ArrayList<>();
            List<String> console = new ArrayList<>();
            page.onResponse(r -> {
                if (r.status() >= 400 && !"image".equals(r.request().resourceType()))
                    http.add(r.status() + " " + r.request().method() + " " + r.url());
            });
            page.onConsoleMessage(m -> {
                if ("error".equals(m.type())) console.add(m.text().length() > 200 ? m.text().substring(0, 200) : m.text());
            });
            page.onPageError(e -> console.add("PAGEERROR " + (e.length() > 300 ? e.substring(0, 300) : e)));

            page.navigate(EnvConfig.adminBaseUrl() + "/");
            page.waitForTimeout(2500);
            if (page.url().contains("sign-in")) {
                new AdminLoginPage(page).open().login(EnvConfig.adminUsername(), EnvConfig.adminPassword());
                page.waitForURL(u -> !u.contains("sign-in"));
                page.waitForTimeout(2000);
                ctx.storageState(new BrowserContext.StorageStateOptions().setPath(state));
            }

            // Страховка: любые изменяющие запросы (POST/PUT/PATCH/DELETE) обходчик НЕ пропускает на сервер.
            List<String> writes = new ArrayList<>();
            page.route("**/api/**", r -> {
                String m = r.request().method();
                if (m.equals("GET") || m.equals("OPTIONS") || m.equals("HEAD") || r.request().url().contains("/token")) {
                    r.resume();
                } else {
                    writes.add(m + " " + r.request().url());
                    r.abort();
                }
            });

            for (String route : routes) {
                writes.clear();
                http.clear();
                console.clear();
                long t0 = System.currentTimeMillis();
                // Формат строки: «/путь» или «/путь | click=Подпись кнопки» (нажать кнопку и показать сообщения формы).
                String clickName = null;
                if (route.contains("|")) {
                    clickName = route.substring(route.indexOf("click=") + 6).strip();
                    route = route.substring(0, route.indexOf('|')).strip();
                }
                try {
                    page.navigate(route.startsWith("http") ? route : EnvConfig.adminBaseUrl() + route);
                    try {
                        page.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE,
                                new Page.WaitForLoadStateOptions().setTimeout(12_000));
                    } catch (RuntimeException slow) {
                        out.append("   (сеть не затихла за 12 с)\n");
                    }
                    page.waitForTimeout(700);
                    out.append("\n=== ").append(route).append("  →  ").append(page.url())
                            .append("  (").append(System.currentTimeMillis() - t0).append(" ms)\n");
                    if (clickName == null) {
                        out.append(page.evaluate(PASSPORT_JS)).append('\n');
                    } else {
                        page.locator("main").getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                                new com.microsoft.playwright.Locator.GetByRoleOptions().setName(clickName).setExact(true)).last().click();
                        page.waitForTimeout(1500);
                        out.append("   после «").append(clickName).append("»: url=").append(page.url()).append('\n');
                        out.append("   сообщения: ").append(page.evaluate(MESSAGES_JS)).append('\n');
                        for (String w : writes) out.append("   [write BLOCKED] ").append(w).append('\n');
                    }
                } catch (RuntimeException e) {
                    out.append("\n=== ").append(route).append("  ОШИБКА: ").append(e.getMessage()).append('\n');
                }
                for (String h : http) out.append("   [http] ").append(h).append('\n');
                for (String c : console) out.append("   [console] ").append(c).append('\n');
            }
            browser.close();
        }
        Files.writeString(Path.of(args[1]), out);
        System.out.println("Готово: " + args[1] + " (" + routes.size() + " страниц)");
    }
}
