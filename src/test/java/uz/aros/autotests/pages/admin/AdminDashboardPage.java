package uz.aros.autotests.pages.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;
import org.junit.jupiter.api.Assertions;
import uz.aros.autotests.config.EnvConfig;

/**
 * Главная страница админки (Dashboard, {@code /}) — на неё попадают сразу после входа.
 *
 * <p>Блоки страницы (staging, 27.11.2026): «Branch debt limit» (сводка лимитов долга филиалов, вкладки
 * филиалов, ссылка «Go to list»), «Cashier Report» (касса по выбранному складу, кнопка «Refresh») и
 * «Branch service rating» (рейтинг обслуживания с периодами Today / 7 days / 30 days).
 */
public class AdminDashboardPage extends AdminPage {

    public AdminDashboardPage(Page page) {
        super(page);
    }

    @Step("Открыть Dashboard")
    public AdminDashboardPage open() {
        page.navigate(EnvConfig.adminBaseUrl() + "/");
        heading("Home").waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return this;
    }

    /**
     * Проверка «вход выполнен»: мы ушли со страницы входа, сессия записана в localStorage и видна шапка
     * с кнопкой пользователя. Одного URL мало — при ошибке API страница может «зависнуть» на загрузке.
     */
    @Step("Проверить, что вход в админ-панель выполнен успешно")
    public AdminDashboardPage assertLoggedIn() {
        page.waitForURL(url -> !url.contains("sign-in"), new Page.WaitForURLOptions().setTimeout(20_000));
        shell().avatarButton().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        Assertions.assertNotNull(page.evaluate("() => localStorage.getItem('user')"),
                "После входа в localStorage должна появиться запись «user» с сессией, но её нет");
        return this;
    }

    public Locator heading(String text) {
        return main().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName(text).setExact(true)).first();
    }

    /** Вкладки филиалов/складов (их несколько десятков — по одной на склад). */
    public Locator warehouseTabs() {
        return main().getByRole(AriaRole.TAB);
    }

    public Locator goToDebtLimitsLink() {
        return link("Go to list");
    }

    public Locator refreshButton() {
        return button("Refresh");
    }
}
