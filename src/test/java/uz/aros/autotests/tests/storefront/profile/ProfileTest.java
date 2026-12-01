package uz.aros.autotests.tests.storefront.profile;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AuthenticatedUiTest;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.i18n.Text;
import uz.aros.autotests.pages.storefront.components.Header;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Профиль: личные данные, меню разделов, окно удаления аккаунта (подтверждение НЕ нажимается). */
@Epic("Storefront")
@Feature("Личные данные и профиль")
@Tag("profile")
public class ProfileTest extends AuthenticatedUiTest {

    @Test
    @Tag("PRF-001")
    @P1
    @Smoke
    @DisplayName("PRF-001 · Личные данные: имя, фамилия, телефон, пол и роль клиента")
    void personalDataIsShown() {
        page.navigate(EnvConfig.baseUrl() + "/profile/account");

        for (String label : new String[]{"Имя", "Фамилия", "Номер телефона", "Пол"}) {
            assertThat(page.getByText(label).first()).isVisible();
        }
        // Подпись роли не захардкожена: с 17.11.2026 профиль показывает название роли клиента (ClientRole), которое
        // ввёл админ (у тестового мастера на staging сейчас «B2M»), а если названия нет — перевод роли («Мастер»).
        // Ожидаемый текст берём оттуда же, откуда его берёт сайт, — из user/me.
        String expectedRole = expectedRoleLabel();
        assertThat(page.getByText(expectedRole, new com.microsoft.playwright.Page.GetByTextOptions().setExact(true)).first()).isVisible();
    }

    /** Подпись роли в профиле: client_role_name из user/me, а если он пуст — перевод системной роли. */
    private static String expectedRoleLabel() {
        com.google.gson.JsonObject me = uz.aros.autotests.playwrightsupport.StorefrontApi
                .get(uz.aros.autotests.playwrightsupport.StorefrontApi.baseUrl().replace("/web/v2/", "/v1/") + "user/me/").json();
        if (me.has("client_role_name") && !me.get("client_role_name").isJsonNull()
                && !me.get("client_role_name").getAsString().isBlank()) {
            return me.get("client_role_name").getAsString().trim();
        }
        String role = me.has("role") && !me.get("role").isJsonNull() ? me.get("role").getAsString() : "";
        return switch (role) {
            case "master" -> "Мастер";
            case "business_partner" -> "Бизнес партнер";
            default -> "Клиент";
        };
    }

    @ParameterizedTest(name = "PRF-010 · пункт меню «{0}» → {1}")
    @CsvSource({
            "Мои заказы,/profile/orders",
            "Баллы,/profile/transactions",
            "Уведомления,/profile/notifications",
            "Мои запросы,/profile/request",
            "Спецзаказ,/profile/sales-window"})
    @Tag("PRF-010")
    @P2
    @DisplayName("PRF-010 · Пункты меню профиля открывают свои разделы")
    void profileMenuNavigates(String item, String expectedPath) {
        page.navigate(EnvConfig.baseUrl() + "/profile");

        page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(item).setExact(true)).click();

        page.waitForURL(url -> url.contains(expectedPath));
        assertThat(page.getByText(item).first()).isVisible();
    }

    @Test
    @Tag("PRF-010")
    @P2
    @DisplayName("PRF-010 · Пункт «Мой кошелек» открывает раздел кошелька")
    void walletMenuItemNavigates() {
        page.navigate(EnvConfig.baseUrl() + "/profile");

        page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(Text.MY_WALLET.get()).setExact(true)).click();

        page.waitForURL(url -> url.contains("/profile/") && !url.endsWith("/profile"));
        Assertions.assertFalse(page.url().contains("/404"), "Раздел кошелька вернул 404: " + page.url());
    }

    @Test
    @Tag("PRF-013")
    @P3
    @DisplayName("PRF-013 · Окно «Удалить аккаунт» можно закрыть без удаления")
    void deleteAccountDialogCanBeDismissed() {
        page.navigate(EnvConfig.baseUrl() + "/profile");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Text.DELETE_ACCOUNT.get())).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();

        // ВАЖНО: подтверждающую кнопку не нажимаем никогда — закрываем окно клавишей Escape.
        page.keyboard().press("Escape");

        assertThat(page.getByRole(AriaRole.DIALOG)).hasCount(0);
        assertThat(new Header(page).profileLink()).isVisible();
    }
}
