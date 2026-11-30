package uz.aros.autotests.tests.admin.general;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;
import uz.aros.autotests.pages.admin.components.AdminShell;
import uz.aros.autotests.pages.admin.components.AdminTable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Общие проверки интерфейса админки: все страницы меню открываются без ошибок, меню, пагинация, язык.
 *
 * <p>Главный тест здесь — {@link #everyMenuPageOpensWithoutErrors(AdminPages)}: он параметризован списком
 * {@link AdminPages} и запускается по разу на КАЖДУЮ из страниц меню. Это и есть ответ на вопрос «админка
 * вообще жива перед релизом?» — если хоть одна страница отдаёт 5xx, 403/404 или падает с JS-ошибкой,
 * в отчёте будет видно, какая именно.
 */
@Epic("Admin panel")
@Feature("Общие проверки интерфейса")
@Tag("admin-general")
public class AdminNavigationTest extends AdminUiTest {

    @ParameterizedTest(name = "GEN-003 · Страница открывается без ошибок: {0}")
    @EnumSource(AdminPages.class)
    @Tag("GEN-003")
    @Tag("GEN-004")
    @P2
    @Smoke
    void everyMenuPageOpensWithoutErrors(AdminPages target) {
        List<String> serverErrors = new CopyOnWriteArrayList<>();
        List<String> scriptErrors = new CopyOnWriteArrayList<>();
        page.onResponse(r -> {
            if (r.status() >= 500) serverErrors.add(r.status() + " " + r.request().method() + " " + r.url());
        });
        page.onPageError(scriptErrors::add);

        AdminPage admin = new AdminPage(page).open(target);
        try {
            page.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE,
                    new com.microsoft.playwright.Page.WaitForLoadStateOptions().setTimeout(15_000));
        } catch (com.microsoft.playwright.TimeoutError stillLoading) {
            // Некоторые страницы держат фоновые запросы (чат, уведомления) — это не ошибка.
        }

        String url = page.url();
        Assertions.assertFalse(url.contains("/sign-in"), "Страницу " + target.path + " выбросило на вход — сессия не принята");
        for (String errorPage : new String[]{"/401", "/403", "/404", "/500", "/503"}) {
            Assertions.assertFalse(url.endsWith(errorPage), "Страница " + target.path + " открыла экран ошибки " + errorPage);
        }
        Assertions.assertFalse(admin.text().contains("Page Not Found"), "Страница " + target.path + " показывает «Page Not Found»");
        if (!target.columns.isEmpty()) {
            assertColumns(admin, target.columns);
        }
        if (target.inSidebar()) {
            // Активный пункт меню подсвечен: у его ссылки стоит aria-current="page".
            assertThat(admin.shell().sidebarLink(target.path)).hasAttribute("aria-current", "page");
        }
        Assertions.assertTrue(serverErrors.isEmpty(), "Ответы сервера 5xx на странице " + target.path + ": " + serverErrors);
        Assertions.assertTrue(scriptErrors.isEmpty(), "JS-ошибки на странице " + target.path + ": " + scriptErrors);
    }

    @Test
    @Tag("GEN-X01")
    @P2
    @Smoke
    @DisplayName("GEN-X01 · Боковое меню: 13 групп и все пункты ведут на страницы из карты админки")
    void sidebarContainsAllGroupsAndPages() {
        AdminPage admin = new AdminPage(page).open(AdminPages.DASHBOARD);
        AdminShell shell = admin.shell();

        List<String> groups = new ArrayList<>();
        for (AdminPages target : AdminPages.values()) {
            if (!target.group.isEmpty() && !groups.contains(target.group)) groups.add(target.group);
        }
        for (String group : groups) {
            shell.expandGroup(group);
        }
        List<String> missing = new ArrayList<>();
        for (AdminPages target : AdminPages.values()) {
            if (target.inSidebar() && shell.sidebarLink(target.path).count() == 0) missing.add(target.toString());
        }
        Assertions.assertTrue(missing.isEmpty(), "В боковом меню нет пунктов: " + missing);
        // И наоборот: в меню не появилось страниц, которых ещё нет в карте (значит, их никто не проверяет).
        @SuppressWarnings("unchecked")
        List<String> hrefs = (List<String>) page.evaluate("() => [...document.querySelectorAll('aside a')].map(a => a.getAttribute('href'))");
        List<String> known = java.util.Arrays.stream(AdminPages.values()).map(p -> p.path).toList();
        List<String> unknown = hrefs.stream().filter(h -> !known.contains(h)).toList();
        Assertions.assertTrue(unknown.isEmpty(), "В меню появились новые страницы — добавьте их в AdminPages: " + unknown);
    }

    @Test
    @Tag("GEN-X02")
    @P3
    @DisplayName("GEN-X02 · Сворачивание и разворачивание бокового меню")
    void sidebarCollapsesAndExpands() {
        AdminShell shell = new AdminPage(page).open(AdminPages.ORDERS).shell();
        double expandedWidth = shell.sidebarWidth();

        shell.collapseButton().click();
        page.waitForCondition(shell::isCollapsed);
        page.waitForCondition(() -> shell.sidebarWidth() < expandedWidth);

        shell.collapseButton().click();
        page.waitForCondition(() -> !shell.isCollapsed());
        page.waitForCondition(() -> shell.sidebarWidth() >= expandedWidth - 1);
    }

    @Test
    @Tag("GEN-001")
    @P2
    @DisplayName("GEN-001 · Пагинация и размер страницы работают на списках заказов, пользователей и товаров")
    void paginationAndPageSize() {
        for (AdminPages target : new AdminPages[]{AdminPages.ORDERS, AdminPages.USERS, AdminPages.PRODUCTS}) {
            AdminTable table = openList(target).table().waitForRows();
            Assertions.assertEquals(10, table.rowCount(), "По умолчанию в списке " + target.path + " ожидалось 10 строк");
            String firstOnPageOne = table.firstRowText();

            table.goToPage(2);
            Assertions.assertNotEquals(firstOnPageOne, table.firstRowText(), "Вторая страница " + target.path + " показала те же строки");
            table.goToPage(1);
            Assertions.assertEquals(firstOnPageOne, table.firstRowText(), "Возврат на первую страницу " + target.path + " показал другие строки");

            table.setPageSize(20);
            Assertions.assertEquals(20, table.rowCount(), "После выбора размера 20 в списке " + target.path + " другое число строк");
        }
    }

    @Test
    @Tag("GEN-005")
    @P3
    @DisplayName("GEN-005 · Переключение языка интерфейса En → Ru → Oʻz → En")
    void languageSwitch() {
        AdminPage admin = new AdminPage(page).open(AdminPages.ORDERS);
        AdminShell shell = admin.shell();
        admin.table().waitForRows();
        String english = shell.sidebar().innerText();

        shell.switchLanguage("Ru");
        page.waitForCondition(() -> "ru".equals(shell.currentLanguage()));
        page.waitForCondition(() -> !shell.sidebar().innerText().equals(english));
        String russian = shell.sidebar().innerText();
        Assertions.assertTrue(russian.matches("(?s).*[А-Яа-я]{4,}.*"), "После выбора «Ru» меню должно быть на русском: " + russian);
        Assertions.assertFalse(russian.contains("Products actions"), "После выбора «Ru» в меню остались английские подписи");

        shell.switchLanguage("Oʻz");
        page.waitForCondition(() -> "uz".equals(shell.currentLanguage()));
        page.waitForCondition(() -> !shell.sidebar().innerText().equals(russian));

        shell.switchLanguage("En");
        page.waitForCondition(() -> "en".equals(shell.currentLanguage()));
        page.waitForCondition(() -> shell.sidebar().innerText().equals(english));
    }

    @Test
    @Tag("GEN-X03")
    @Tag("known-defect")
    @P3
    @DisplayName("GEN-X03 · В таблицах нет «сырых» значений: статус кошелька «free» должен быть переведён")
    void noRawStatusValuesInUsersList() {
        AdminPage admin = openList(AdminPages.USERS);
        admin.table().waitForRows();
        int statusColumn = admin.table().headers().indexOf("Wallet Status");

        // Известный дефект: рядом с «Blocked» и «No wallet» статус активного кошелька выводится как есть из базы —
        // «free» (с маленькой буквы, без перевода). То же значение на страницах Wallet и Debt limit.
        List<String> statuses = admin.table().column(statusColumn);
        Assertions.assertFalse(statuses.contains("free"), "В колонке «Wallet Status» выводится сырое значение «free»: " + statuses);
    }

    @Test
    @Tag("GEN-X04")
    @P2
    @DisplayName("GEN-X04 · Несуществующий адрес показывает страницу 404 с кнопкой возврата на главную")
    void unknownUrlShowsNotFoundPage() {
        page.navigate(EnvConfig.adminBaseUrl() + "/no-such-page-autotest");

        assertThat(page.getByText("Page Not Found")).isVisible();
        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Page.GetByRoleOptions().setName("Back to Home")).click();
        page.waitForURL(url -> url.equals(EnvConfig.adminBaseUrl() + "/"));
    }

    @Test
    @Tag("GEN-X05")
    @Tag("known-defect")
    @P2
    @DisplayName("GEN-X05 · В админке нет страницы самостоятельной регистрации /sign-up")
    void signUpTemplatePageIsNotExposed() {
        page.navigate(EnvConfig.adminBaseUrl() + "/sign-up");
        page.waitForLoadState();
        page.waitForTimeout(1_500);

        // Известный дефект: по адресу /sign-up открывается страница шаблона «Shadcn Admin» с формой
        // «Create an account» и кнопками GitHub / Facebook. Регистрации в админке быть не должно.
        Assertions.assertFalse(page.locator("body").innerText().contains("Create an account"),
                "По адресу /sign-up доступна шаблонная страница регистрации «Create an account»");
    }

    @Test
    @Tag("GEN-X06")
    @P1
    @DisplayName("GEN-X06 · Поиск в шапке фильтрует текущий список и попадает в адрес страницы")
    void headerSearchFiltersCurrentList() {
        AdminPage admin = openList(AdminPages.BRANDS);
        admin.table().waitForRows();

        admin.shell().searchInput().fill("Samsung");
        admin.shell().searchInput().press("Enter");

        page.waitForURL(url -> url.contains("search=Samsung"));
        page.waitForCondition(() -> admin.table().rowCount() > 0
                && admin.table().column(1).stream().allMatch(title -> title.toLowerCase().contains("samsung")));
    }
}
