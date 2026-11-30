package uz.aros.autotests.tests.admin.users;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;

import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Разделы «Users» и «Billing»: пользователи, роли клиентов, привязка к продавцу, заявки; кассы и переводы.
 *
 * <p>Только чтение и валидация: смена роли клиента, одобрение заявки, операции с кассой и переводы денег
 * затрагивают реальных пользователей staging и здесь не выполняются.
 */
@Epic("Admin panel")
@Feature("Пользователи и касса")
@Tag("admin-users")
public class UsersTest extends AdminUiTest {

    @Test
    @Tag("USR-001")
    @P1
    @Smoke
    @DisplayName("USR-001 · Пользователи: колонки, фильтры по складу, роли и кошельку, поиск по телефону")
    void usersListFiltersAndSearch() {
        AdminPage admin = openList(AdminPages.USERS);
        admin.table().waitForRows();

        for (String filter : new String[]{"All warehouses", "Role", "Wallet", "Search"}) {
            assertThat(admin.button(filter)).isVisible();
        }
        assertThat(admin.button("Download")).isVisible();

        // Поиск: берём телефон реального пользователя из таблицы и ищем его через шапку.
        String phone = admin.table().column(2).stream().filter(p -> p.startsWith("+998")).findFirst().orElseThrow();
        admin.shell().searchInput().fill(phone.substring(1));
        admin.shell().searchInput().press("Enter");
        page.waitForCondition(() -> admin.table().rowCount() > 0 && admin.table().column(2).stream().allMatch(phone::equals),
                new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
    }

    @Test
    @Tag("USR-X01")
    @P2
    @DisplayName("USR-X01 · Карточка пользователя: личные данные, статус аккаунта, баланс")
    void userCard() {
        guardWrites();
        AdminPage admin = openList(AdminPages.USERS);
        admin.table().waitForRows();
        int row = 0;
        List<String> phones = admin.table().column(2);
        for (int i = 0; i < phones.size(); i++) {
            if (phones.get(i).startsWith("+998")) { row = i; break; }
        }
        String id = admin.table().cell(row, 0);

        admin.table().rows().nth(row).click();

        page.waitForURL(url -> url.endsWith("/users/user/edit/" + id));
        assertTextsPresent(admin, "Personal information", "FIRST NAME", "LAST NAME", "PHONE NUMBER", "Account status", "Balance details");
        assertThat(admin.button("Edit")).isVisible();
        assertNothingWasSent("Просмотр карточки пользователя");
    }

    @Test
    @Tag("USR-003")
    @P1
    @DisplayName("USR-003 · Роли клиентов: список и форма создания с обязательным названием")
    void clientRolesListAndFormValidation() {
        guardWrites();
        AdminPage admin = openList(AdminPages.CLIENT_ROLES);
        admin.table().waitForRows();

        admin.link("Add role").click();
        page.waitForURL(url -> url.endsWith("/users/client-roles/create"));
        assertTextsPresent(admin, "Create client role", "Name *", "Base type *", "Enable wallet", "Max debt amount",
                "Max debt days", "Category price maps");

        admin.button("Save").click();

        assertThat(admin.main().getByText("Name is required")).isVisible();
        assertNothingWasSent("Роль клиента без названия");
    }

    @Test
    @Tag("USR-004")
    @P2
    @DisplayName("USR-004 · Системные роли B2C / B2M / B2B есть в списке и помечены «System»")
    void systemClientRolesArePresent() {
        AdminPage admin = openList(AdminPages.CLIENT_ROLES);
        admin.table().waitForRows();
        List<String> names = admin.table().column(0);

        for (String role : new String[]{"B2C", "B2M", "B2B"}) {
            Assertions.assertTrue(names.stream().anyMatch(n -> n.equals(role + " System")),
                    "В списке ролей нет системной роли «" + role + "» с пометкой System: " + names);
        }
        // Лимиты системных ролей — верхняя граница для всех остальных (PRD: мастер ≤ 20 млн, бизнес ≤ 600 млн).
        int limitColumn = admin.table().headers().indexOf("Max debt amount");
        int b2b = names.indexOf("B2B System");
        Assertions.assertEquals("600 000 000", admin.table().cell(b2b, limitColumn), "Лимит системной роли B2B");
    }

    @Test
    @Tag("USR-006")
    @P2
    @DisplayName("USR-006 · «Seller & Client»: список привязок и форма, которую нельзя сохранить пустой")
    void sellerClientListAndEmptyForm() {
        guardWrites();
        AdminPage admin = openList(AdminPages.WORKER_CLIENTS);
        admin.table().waitForRows();

        admin.link("Create").click();
        page.waitForURL(url -> url.endsWith("/users/worker-clients/create"));
        assertTextsPresent(admin, "Seller", "Warehouse");
        assertThat(admin.button("Save")).isDisabled();
        assertNothingWasSent("Пустая привязка продавца и клиентов");
    }

    @Test
    @Tag("USR-X02")
    @P2
    @DisplayName("USR-X02 · Заявки пользователей: колонки, статусы и типы заявок")
    void userRequestsList() {
        AdminPage admin = openList(AdminPages.USER_REQUESTS);
        admin.table().waitForRows();

        assertThat(admin.button("Filter")).isVisible();
        Assertions.assertTrue(List.of("Approved", "Rejected", "Requested", "New", "Pending").containsAll(admin.table().column(3)),
                "Неизвестные статусы заявок: " + admin.table().column(3));
        Assertions.assertTrue(List.of("Master", "Business partner").containsAll(admin.table().column(4)),
                "Неизвестные типы заявок: " + admin.table().column(4));
    }

    @Test
    @Tag("BIL-X01")
    @P2
    @DisplayName("BIL-X01 · Кассы: список и страница документов кассы со статусами")
    void cashiersListAndDocuments() {
        guardWrites();
        AdminPage admin = openList(AdminPages.CASHIER);
        admin.table().waitForRows();
        assertThat(admin.button("Create")).isVisible();
        String id = admin.table().cell(0, 0);

        admin.table().rows().first().click();

        page.waitForURL(url -> url.endsWith("/billing/cachier/" + id));
        assertTextsPresent(admin, "Cashier documents", "Warehouse:", "Receiver cashier", "Selected: 0");
        assertColumns(admin, List.of("Id", "Cashier", "Current holder", "Status", "Opened at", "Stopped at", "Closed at"));
        // Ничего не выбрано — отправлять нечего.
        assertThat(admin.button("Send")).isDisabled();
        assertNothingWasSent("Просмотр документов кассы");
    }

    @Test
    @Tag("BIL-005")
    @P2
    @DisplayName("BIL-005 · Переводы между кассами: список, фильтры и статусы")
    void cashierTransfersList() {
        AdminPage admin = openList(AdminPages.CASHIER_TRANSFER);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Date range", "Sender", "Receiver", "Status", "All Statuses");
        assertThat(admin.button("New Transfer")).isVisible();
        Assertions.assertTrue(List.of("Sent", "Received", "Canceled", "Cancelled").containsAll(admin.table().column(3)),
                "Неизвестные статусы переводов кассы: " + admin.table().column(3));
    }

    @Test
    @Tag("BIL-006")
    @P2
    @DisplayName("BIL-006 · Balance transfer: список переводов и окно «Send Money»")
    void balanceTransfersListAndDialog() {
        guardWrites();
        AdminPage admin = openList(AdminPages.BALANCE_TRANSFER);
        admin.table().waitForRows();

        admin.button("Send Money").click();

        assertThat(admin.dialog()).containsText("Sender cashier");
        assertThat(admin.dialog()).containsText("Receiver cashier");
        assertThat(admin.dialog()).containsText("Note");
    }

    @Test
    @Tag("BIL-007")
    @P3
    @DisplayName("BIL-007 · Перевод без получателя и суммы отправить нельзя")
    void emptyBalanceTransferCannotBeSent() {
        guardWrites();
        AdminPage admin = openList(AdminPages.BALANCE_TRANSFER);
        admin.table().waitForRows();

        admin.button("Send Money").click();

        assertThat(admin.dialog().getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Locator.GetByRoleOptions().setName("Send").setExact(true))).isDisabled();
        assertNothingWasSent("Пустой перевод баланса");
    }
}
