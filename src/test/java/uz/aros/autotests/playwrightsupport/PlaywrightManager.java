package uz.aros.autotests.playwrightsupport;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.reporting.DiagnosticsRegistry;
import uz.aros.autotests.reporting.TestDiagnostics;

/**
 * Отвечает за жизненный цикл объектов Playwright: {@link Playwright} →
 * {@link Browser} → {@link BrowserContext} → {@link Page}.
 *
 * <p>Это "матрёшка", важно понимать, что чем отличается:
 * <ul>
 *   <li>{@link Playwright} — точка входа в библиотеку, запускает
 *       node.js-процесс драйвера "под капотом". Штука тяжёлая, создаём один
 *       раз на класс тестов.</li>
 *   <li>{@link Browser} — сам браузер (Chromium/Firefox/WebKit), один
 *       реальный процесс браузера. Тоже тяжёлый — переиспользуем между
 *       тестами одного класса.</li>
 *   <li>{@link BrowserContext} — изолированная "сессия" внутри браузера:
 *       свои cookies, localStorage, кэш. Примерно как отдельное окно в
 *       режиме инкогнито. Дешёвая в создании — создаём заново перед КАЖДЫМ
 *       тестом, чтобы тесты не влияли друг на друга (например, чтобы логин
 *       в одном тесте не "утёк" в соседний тест).</li>
 *   <li>{@link Page} — одна вкладка внутри контекста. Тесту обычно нужна
 *       только одна вкладка.</li>
 * </ul>
 *
 * <p>Все поля объявлены как {@link ThreadLocal}: если тесты когда-нибудь
 * запустят параллельно (см. junit-platform.properties), у каждого потока
 * будет свой независимый браузер, и потоки не будут "толкать" друг друга
 * за один и тот же объект Page.
 */
public final class PlaywrightManager {

    private static final ThreadLocal<Playwright> PLAYWRIGHT = new ThreadLocal<>();
    private static final ThreadLocal<Browser> BROWSER = new ThreadLocal<>();
    private static final ThreadLocal<BrowserContext> CONTEXT = new ThreadLocal<>();
    private static final ThreadLocal<Page> PAGE = new ThreadLocal<>();
    /** Название текущего теста — для плашки в визуальном режиме. */
    private static final ThreadLocal<String> TEST_TITLE = new ThreadLocal<>();

    /**
     * Скрипт визуального режима, встраивается в каждую страницу до загрузки сайта:
     * красный кружок следует за курсором, на месте клика расходится «волна», элемент под кликом
     * обводится рамкой, а вверху висит плашка с названием теста.
     */
    private static final String WATCH_OVERLAY_JS = """
            (() => {
              if (window.__qaWatch) return; window.__qaWatch = true;
              const ready = (fn) => document.readyState === 'loading'
                  ? document.addEventListener('DOMContentLoaded', fn) : fn();
              ready(() => {
                const style = document.createElement('style');
                style.textContent = `
                  #__qa_cursor{position:fixed;z-index:2147483647;width:22px;height:22px;margin:-11px 0 0 -11px;
                    border-radius:50%;background:rgba(229,57,53,.35);border:2px solid #e53935;pointer-events:none;
                    transition:left .08s linear,top .08s linear;left:-100px;top:-100px}
                  .__qa_ripple{position:fixed;z-index:2147483646;width:14px;height:14px;margin:-7px 0 0 -7px;
                    border-radius:50%;border:3px solid #e53935;pointer-events:none;animation:__qa_r .6s ease-out forwards}
                  @keyframes __qa_r{to{transform:scale(4);opacity:0}}
                  .__qa_hit{outline:3px solid #e53935 !important;outline-offset:2px !important}
                  #__qa_banner{position:fixed;z-index:2147483647;top:6px;left:50%;transform:translateX(-50%);
                    max-width:80%;padding:6px 14px;border-radius:8px;background:rgba(33,33,33,.85);color:#fff;
                    font:600 13px/1.3 Arial,sans-serif;pointer-events:none;white-space:nowrap;overflow:hidden;
                    text-overflow:ellipsis}`;
                document.head.appendChild(style);
                const cursor = document.createElement('div'); cursor.id = '__qa_cursor';
                document.body.appendChild(cursor);
                if (window.__qaTestTitle) {
                  const b = document.createElement('div'); b.id = '__qa_banner';
                  b.textContent = '▶ ' + window.__qaTestTitle; document.body.appendChild(b);
                }
                document.addEventListener('mousemove', e => {
                  cursor.style.left = e.clientX + 'px'; cursor.style.top = e.clientY + 'px';
                }, true);
                document.addEventListener('mousedown', e => {
                  const r = document.createElement('div'); r.className = '__qa_ripple';
                  r.style.left = e.clientX + 'px'; r.style.top = e.clientY + 'px';
                  document.body.appendChild(r); setTimeout(() => r.remove(), 700);
                  const t = e.target instanceof Element ? e.target : null;
                  if (t) { t.classList.add('__qa_hit'); setTimeout(() => t.classList.remove('__qa_hit'), 900); }
                }, true);
              });
            })();
            """;

    private PlaywrightManager() {
    }

    /** Запоминает название теста, который сейчас начнётся (вызывает DiagnosticsExtension перед тестом). */
    public static void setCurrentTestTitle(String title) {
        TEST_TITLE.set(title);
    }

    /** Строка Java → литерал JavaScript в кавычках (с экранированием). */
    private static String jsString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '<' -> sb.append("\\u003c");
                default -> sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }

    /** Запускает Playwright и браузер для текущего потока. Вызывается один раз на класс тестов (@BeforeAll). */
    public static void launchBrowser() {
        Playwright playwright = Playwright.create();
        PLAYWRIGHT.set(playwright);

        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions()
                .setHeadless(EnvConfig.headless())
                // slowMo замедляет каждое действие Playwright на N миллисекунд.
                // В визуальном режиме (-Dwatch=true) это 700 мс по умолчанию — человек
                // успевает глазами следить за каждым кликом. Обычно 0 — без задержки.
                .setSlowMo(EnvConfig.slowMoMs());

        BROWSER.set(playwright.chromium().launch(options));
    }

    /**
     * Создаёт новый изолированный контекст и вкладку для очередного теста.
     * Вызывается перед каждым тестовым методом (@BeforeEach).
     */
    public static Page newPage() {
        return newPage(null, false);
    }

    /**
     * Создаёт чистый контекст и страницу.
     *
     * @param storageState путь к файлу с сохранённой сессией (cookies + localStorage) — так тест стартует
     *                     УЖЕ залогиненным, без повторного входа через форму; {@code null} — гость.
     * @param mobile       {@code true} — эмулировать телефон (узкий экран, touch, мобильный User-Agent):
     *                     сайт переключается на мобильную вёрстку.
     */
    public static Page newPage(java.nio.file.Path storageState, boolean mobile) {
        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                // Некоторые элементы сайта зависят от локали браузера
                // (например, форматирование чисел/дат) — фиксируем ru-RU,
                // чтобы поведение было предсказуемым независимо от машины,
                // на которой запускаются тесты.
                .setLocale("ru-RU");
        if (mobile) {
            contextOptions.setViewportSize(390, 844).setIsMobile(true).setHasTouch(true);
        } else {
            contextOptions.setViewportSize(1440, 900);
        }
        if (storageState != null) {
            contextOptions.setStorageStatePath(storageState);
        }

        BrowserContext context = BROWSER.get().newContext(contextOptions);
        if (EnvConfig.watch()) {
            // Playwright кликает «невидимой мышью» — подсвечиваем курсор, клики и название теста,
            // чтобы человеку было понятно, что именно сейчас происходит.
            String title = TEST_TITLE.get() == null ? "" : TEST_TITLE.get();
            context.addInitScript("window.__qaTestTitle = " + jsString(title) + ";\n" + WATCH_OVERLAY_JS);
        }
        // Таймаут по умолчанию для всех операций ожидания элементов в этом
        // контексте (клики, проверки видимости и т.д.), если не указано иное.
        context.setDefaultTimeout(10_000);
        // Переход на страницу (navigate/reload/goBack) ждёт событие «load», а витрина подгружает ещё и сторонние
        // счётчики (Яндекс.Метрика) — на медленной сети это иногда дольше 10 секунд, хотя сама страница уже готова.
        // Поэтому на переходы — 30 секунд; ожидание элементов и кликов остаётся 10 секунд.
        context.setDefaultNavigationTimeout(30_000);
        CONTEXT.set(context);

        Page page = context.newPage();
        PAGE.set(page);
        // Подписываем страницу на сбор сетевых запросов/ошибок консоли для отчётов
        TestDiagnostics diagnostics = DiagnosticsRegistry.current();
        if (diagnostics != null) {
            diagnostics.attach(page);
        }
        return page;
    }

    /** Нужен для {@link AuthSession}: отдельный контекст для разового входа, чтобы сохранить сессию в файл. */
    public static Browser browser() {
        return BROWSER.get();
    }

    public static Page currentPage() {
        return PAGE.get();
    }

    /** Закрывает контекст (и вкладку вместе с ним) после теста (@AfterEach). Браузер при этом остаётся открытым. */
    public static void closeContext() {
        if (CONTEXT.get() != null) {
            CONTEXT.get().close();
            CONTEXT.remove();
        }
        PAGE.remove();
    }

    /** Останавливает браузер и Playwright после всех тестов класса (@AfterAll). */
    public static void closeBrowser() {
        if (BROWSER.get() != null) {
            BROWSER.get().close();
            BROWSER.remove();
        }
        if (PLAYWRIGHT.get() != null) {
            PLAYWRIGHT.get().close();
            PLAYWRIGHT.remove();
        }
    }
}
