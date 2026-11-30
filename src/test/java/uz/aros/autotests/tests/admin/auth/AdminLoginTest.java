package uz.aros.autotests.tests.admin.auth;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.admin.AdminDashboardPage;
import uz.aros.autotests.pages.admin.AdminLoginPage;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;

import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Авторизация в админ-панели: вход, ошибки входа, защита страниц от гостя, сессия и выход.
 *
 * <p>Это единственный класс админ-тестов, который стартует «гостем» ({@link #authenticated()} = false) —
 * он проверяет саму форму входа. Логин и пароль берутся из {@code ADMIN_USERNAME}/{@code ADMIN_PASSWORD}
 * (или из {@code TEST_USER_*}, см. {@link EnvConfig#adminUsername()}).
 *
 * <p>Тесты выхода и сохранения сессии входят через форму САМИ, а не берут общую сохранённую сессию:
 * выход мог бы «погасить» токен, которым пользуются все остальные тесты прогона.
 */
@Epic("Admin panel")
@Feature("Авторизация и доступ")
@Tag("admin-auth")
public class AdminLoginTest extends AdminUiTest {

    @Override
    protected boolean authenticated() {
        return false;
    }

    private AdminDashboardPage signIn() {
        return new AdminLoginPage(page).open()
                .login(EnvConfig.adminUsername(), EnvConfig.adminPassword())
                .assertLoggedIn();
    }

    @Test
    @Tag("AUTH-001")
    @P1
    @Smoke
    @DisplayName("AUTH-001 · Успешный вход в админку: открыт Dashboard, в шапке кнопка пользователя")
    void successfulLogin() {
        AdminDashboardPage dashboard = signIn();

        assertThat(dashboard.heading("Home")).isVisible();
        assertThat(dashboard.shell().avatarButton()).isVisible();
        assertThat(dashboard.shell().sidebar()).containsText("Orders");
    }

    @Test
    @Tag("AUTH-002")
    @P1
    @DisplayName("AUTH-002 · Вход с неверным паролем: форма остаётся, сессии нет, внутрь не пускает")
    void loginFailsWithWrongPassword() {
        AdminLoginPage loginPage = new AdminLoginPage(page).open();
        List<Integer> tokenStatuses = new ArrayList<>();
        page.onResponse(r -> {
            if (r.url().contains(AdminLoginPage.TOKEN_API_PATH)) tokenStatuses.add(r.status());
        });

        loginPage.login(EnvConfig.adminUsername(), "definitely-wrong-password-123");
        page.waitForCondition(() -> !tokenStatuses.isEmpty());

        Assertions.assertTrue(tokenStatuses.get(0) >= 400, "Сервер должен отклонить неверный пароль, а ответил " + tokenStatuses);
        assertThat(loginPage.submitButton()).isVisible();
        Assertions.assertNull(page.evaluate("() => localStorage.getItem('user')"), "После неудачного входа сессия не должна сохраняться");
        // Доступа к страницам нет: прямой переход возвращает на форму входа.
        page.navigate(EnvConfig.adminBaseUrl() + AdminPages.ORDERS.path);
        page.waitForURL(url -> url.contains("/sign-in"));
    }

    @Test
    @Tag("AUTH-003")
    @P2
    @DisplayName("AUTH-003 · Вход с пустыми полями: валидация обязательных полей, запрос не отправляется")
    void emptyFieldsAreValidated() {
        guardWrites();
        AdminLoginPage loginPage = new AdminLoginPage(page).open();

        loginPage.submit();
        assertThat(loginPage.usernameError()).isVisible();
        assertThat(loginPage.passwordError()).isVisible();

        // Заполнен только логин — ошибка остаётся у пароля.
        loginPage.typeUsername(EnvConfig.adminUsername()).submit();
        assertThat(loginPage.usernameError()).isHidden();
        assertThat(loginPage.passwordError()).isVisible();

        assertNothingWasSent("Форма входа с пустыми полями");
        Assertions.assertTrue(loginPage.isShown(), "Пользователь должен остаться на странице входа");
    }

    @Test
    @Tag("AUTH-004")
    @P3
    @DisplayName("AUTH-004 · Пароль скрыт по умолчанию, «глаз» показывает и снова скрывает его")
    void passwordIsMaskedAndToggleRevealsIt() {
        AdminLoginPage loginPage = new AdminLoginPage(page).open().typePassword("Secret-12345");

        assertThat(loginPage.passwordInput()).hasAttribute("type", "password");
        loginPage.togglePasswordVisibility();
        assertThat(loginPage.passwordInput()).hasAttribute("type", "text");
        assertThat(loginPage.passwordInput()).hasValue("Secret-12345");
        loginPage.togglePasswordVisibility();
        assertThat(loginPage.passwordInput()).hasAttribute("type", "password");
    }

    @Test
    @Tag("AUTH-005")
    @P3
    @DisplayName("AUTH-005 · «Forgot password?» открывает страницу восстановления с формой")
    void forgotPasswordLinkOpensRecoveryPage() {
        AdminLoginPage loginPage = new AdminLoginPage(page).open();

        loginPage.forgotPasswordLink().click();

        page.waitForURL(url -> url.contains("/forgot-password"));
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
                new com.microsoft.playwright.Page.GetByRoleOptions().setName("Forgot Password"))).isVisible();
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Page.GetByRoleOptions().setName("Continue"))).isVisible();
    }

    @Test
    @Tag("AUTH-X01")
    @Tag("known-defect")
    @P3
    @DisplayName("AUTH-X01 · Страница восстановления пароля — не шаблон: без «Shadcn Admin», email и ссылки на регистрацию")
    void forgotPasswordPageIsNotTemplateLeftover() {
        page.navigate(EnvConfig.adminBaseUrl() + "/forgot-password");
        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Page.GetByRoleOptions().setName("Continue")).waitFor();
        String text = page.locator("body").innerText();

        // Известный дефект: страница осталась от шаблона «Shadcn Admin» — заголовок чужого продукта, восстановление
        // по email (в админке вход по номеру телефона) и ссылка «Sign up» на несуществующую регистрацию.
        Assertions.assertFalse(text.contains("Shadcn Admin"), "На странице восстановления пароля остался заголовок шаблона «Shadcn Admin»");
        Assertions.assertFalse(text.contains("Sign up"), "На странице восстановления пароля есть ссылка «Sign up», хотя регистрации в админке нет");
    }

    @Test
    @Tag("AUTH-X02")
    @Tag("known-defect")
    @P3
    @DisplayName("AUTH-X02 · Ссылки «Terms of Service» и «Privacy Policy» на странице входа ведут на существующие страницы")
    void termsAndPrivacyLinksAreNotBroken() {
        for (String path : new String[]{"/terms", "/privacy"}) {
            page.navigate(EnvConfig.adminBaseUrl() + path);
            page.waitForLoadState();
            page.waitForTimeout(1_000);
            // Известный дефект: обе ссылки со страницы входа открывают «404 Page Not Found».
            Assertions.assertFalse(page.locator("body").innerText().contains("Page Not Found"),
                    "Ссылка со страницы входа " + path + " открывает страницу 404");
        }
    }

    @Test
    @Tag("AUTH-006")
    @P1
    @DisplayName("AUTH-006 · Прямой URL без авторизации: редирект на /sign-in, данные не показаны")
    void guestIsRedirectedToSignIn() {
        for (AdminPages target : new AdminPages[]{AdminPages.ORDERS, AdminPages.USERS, AdminPages.WALLET_TRANSACTIONS}) {
            page.navigate(EnvConfig.adminBaseUrl() + target.path);
            page.waitForURL(url -> url.contains("/sign-in"));
            assertThat(new AdminLoginPage(page).usernameInput()).isVisible();
            Assertions.assertEquals(0, page.locator("main table tbody tr").count(),
                    "Гостю не должны показываться данные страницы " + target.path);
        }
    }

    @Test
    @Tag("AUTH-007")
    @P2
    @DisplayName("AUTH-007 · Сессия сохраняется после перезагрузки страницы и в новой вкладке")
    void sessionSurvivesReloadAndNewTab() {
        signIn();

        page.reload();
        new AdminDashboardPage(page).assertLoggedIn();

        com.microsoft.playwright.Page secondTab = page.context().newPage();
        secondTab.navigate(EnvConfig.adminBaseUrl() + AdminPages.ORDERS.path);
        secondTab.locator("main table tbody tr").first().waitFor();
        Assertions.assertFalse(secondTab.url().contains("/sign-in"), "В новой вкладке пользователь должен остаться авторизованным");
    }

    @Test
    @Tag("AUTH-008")
    @P1
    @Smoke
    @DisplayName("AUTH-008 · Выход из админки: редирект на /sign-in, сессия очищена, «Назад» не открывает данные")
    void logoutEndsSession() {
        AdminDashboardPage dashboard = signIn();
        new AdminPage(page).open(AdminPages.ORDERS).table().waitForRows();

        dashboard.shell().logout();

        assertThat(new AdminLoginPage(page).usernameInput()).isVisible();
        Assertions.assertNull(page.evaluate("() => localStorage.getItem('user')"), "После выхода запись сессии должна быть удалена");
        // «Назад» возвращает адрес прошлой страницы, но данные без сессии показываться не должны:
        // приложение либо снова уводит на вход, либо оставляет пустой экран.
        page.goBack();
        page.waitForTimeout(3_000);
        Assertions.assertEquals(0, page.locator("main table tbody tr").count(),
                "После выхода кнопка «Назад» не должна показывать данные (страница: " + page.url() + ")");
        Assertions.assertNull(page.evaluate("() => localStorage.getItem('user')"), "Сессия не должна восстановиться после «Назад»");
    }
}
