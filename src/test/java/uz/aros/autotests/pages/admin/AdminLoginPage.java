package uz.aros.autotests.pages.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;
import uz.aros.autotests.config.EnvConfig;

/**
 * Page Object страницы входа в админ-панель ({@code /sign-in}).
 *
 * <p>Это отдельное приложение (другой домен, другая вёрстка), поэтому у него свой пакет
 * {@code pages.admin}, независимый от {@code pages.storefront}. В отличие от витрины (вход по телефону
 * в всплывающем окне), здесь обычная страница «username + password».
 *
 * <p>Что известно о форме (проверено на staging 27.11.2026):
 * <ul>
 *   <li>поля — {@code input[name=username]} и {@code input[name=password]};</li>
 *   <li>кнопка-«глаз» справа от пароля — единственная кнопка {@code type=button} внутри формы;</li>
 *   <li>пустые поля проверяет сам фронтенд: под полем появляется текст «Please enter your username» /
 *       «Please enter your password», запрос на сервер при этом не уходит;</li>
 *   <li>гостя с любой внутренней страницы перебрасывает на {@code /sign-in}.</li>
 * </ul>
 */
public class AdminLoginPage extends BasePage {

    /** Адрес API входа — по нему тесты проверяют, ушёл ли запрос на сервер. */
    public static final String TOKEN_API_PATH = "/api/admin/users/token/";

    private final Locator usernameInput;
    private final Locator passwordInput;
    private final Locator submitButton;
    private final Locator passwordToggle;

    public AdminLoginPage(Page page) {
        super(page);
        this.usernameInput = page.locator("input[name='username']");
        this.passwordInput = page.locator("input[name='password']");
        // У кнопки нет явного атрибута type="submit" (он подразумевается), поэтому ищем по роли и подписи.
        this.submitButton = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Login").setExact(true));
        this.passwordToggle = page.locator("form button[type='button']");
    }

    @Step("Открыть страницу входа в админ-панель")
    public AdminLoginPage open() {
        page.navigate(EnvConfig.adminBaseUrl() + "/sign-in");
        usernameInput.waitFor();
        return this;
    }

    @Step("Войти в админ-панель под логином {username}")
    public AdminDashboardPage login(String username, String password) {
        usernameInput.fill(username);
        passwordInput.fill(password);
        submitButton.click();
        return new AdminDashboardPage(page);
    }

    @Step("Нажать «Login», не меняя поля")
    public AdminLoginPage submit() {
        submitButton.click();
        return this;
    }

    @Step("Ввести логин {username}")
    public AdminLoginPage typeUsername(String username) {
        usernameInput.fill(username);
        return this;
    }

    @Step("Ввести пароль")
    public AdminLoginPage typePassword(String password) {
        passwordInput.fill(password);
        return this;
    }

    @Step("Нажать на «глаз» — показать/скрыть пароль")
    public AdminLoginPage togglePasswordVisibility() {
        passwordToggle.click();
        return this;
    }

    public Locator usernameInput() {
        return usernameInput;
    }

    public Locator passwordInput() {
        return passwordInput;
    }

    public Locator submitButton() {
        return submitButton;
    }

    /** Сообщение валидации под полем «Username» (текст задаёт фронтенд). */
    public Locator usernameError() {
        return page.getByText("Please enter your username");
    }

    /** Сообщение валидации под полем «Password». */
    public Locator passwordError() {
        return page.getByText("Please enter your password");
    }

    public Locator forgotPasswordLink() {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Forgot password?"));
    }

    /** Мы на странице входа? (URL + видимая форма) — используется в проверках «не пустило внутрь». */
    public boolean isShown() {
        return page.url().contains("/sign-in") && usernameInput.isVisible();
    }
}
