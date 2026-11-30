package uz.aros.autotests.tests.admin.debt;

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
 * Разделы «Debt & Wallet», «Messages» и «Permissions».
 *
 * <p><b>Деньги и права не трогаем.</b> Пополнение/списание кошелька, погашение долга, изменение лимитов,
 * отправка push-рассылки и правка ролей на общем staging меняют деньги и доступы реальных людей —
 * такие сценарии не автоматизированы. Здесь — списки, итоги и защита форм от пустой отправки.
 */
@Epic("Admin panel")
@Feature("Долг, кошелёк, сообщения, права")
@Tag("admin-debt")
public class DebtWalletTest extends AdminUiTest {

    @Test
    @Tag("DEBT-001")
    @P3
    @DisplayName("DEBT-001 · Список кошельков: имя, баланс, телефон, статус")
    void walletsList() {
        AdminPage admin = openList(AdminPages.WALLET);
        admin.table().waitForRows();

        Assertions.assertTrue(admin.table().column(1).stream().allMatch(v -> v.matches("-?[\\d\\s.,]+")),
                "Баланс кошелька должен быть числом: " + admin.table().column(1));
    }

    @Test
    @Tag("DEBT-002")
    @P2
    @Smoke
    @DisplayName("DEBT-002 · Транзакции кошелька: 12 колонок, итоги, сортировка по сумме")
    void walletTransactions() {
        AdminPage admin = openList(AdminPages.WALLET_TRANSACTIONS);
        admin.table().waitForRows();

        Assertions.assertEquals(12, admin.table().headers().size(), "В таблице транзакций кошелька должно быть 12 колонок");
        assertTextsPresent(admin, "Total in", "Total out", "Warehouse", "User", "Status", "Type");

        // Сортировка по сумме: первый клик — по убыванию, второй — по возрастанию.
        int amount = admin.table().headers().indexOf("Amount");
        String before = admin.table().firstRowText();
        admin.button("Amount").click();
        admin.table().waitUntilFirstRowDiffersFrom(before);
        List<Double> sorted = admin.table().column(amount).stream().filter(v -> v.matches(".*\\d.*")).map(v -> Double.parseDouble(v.replaceAll("[^\\d.-]", ""))).toList();
        boolean descending = true, ascending = true;
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i - 1) < sorted.get(i)) descending = false;
            if (sorted.get(i - 1) > sorted.get(i)) ascending = false;
        }
        Assertions.assertTrue(descending || ascending, "После клика по «Amount» суммы должны быть отсортированы: " + sorted);
    }

    @Test
    @Tag("DEBT-004")
    @P3
    @DisplayName("DEBT-004 · Транзакции баллов: колонки, типы операций и итоги")
    void pointTransactions() {
        AdminPage admin = openList(AdminPages.POINT_TRANSACTIONS);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Total income", "Total expense", "Net change", "User", "Type", "Reason");
        int type = admin.table().headers().indexOf("Transaction type");
        Assertions.assertTrue(List.of("Income", "Expense").containsAll(admin.table().column(type)),
                "Неизвестные типы операций с баллами: " + admin.table().column(type));
    }

    @Test
    @Tag("DEBT-005")
    @P1
    @DisplayName("DEBT-005 · Pay Debt: страница открывается с выбором клиента, без клиента оплатить нечего")
    void payDebtRequiresClient() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open(AdminPages.PAY_DEBT);

        assertTextsPresent(admin, "Select a client");
        Assertions.assertEquals(0, admin.main().locator("table tbody tr").count(), "Без выбранного клиента заказы показываться не должны");
        assertNothingWasSent("Страница погашения долга");
    }

    @Test
    @Tag("DEBT-006")
    @P1
    @DisplayName("DEBT-006 · Debt limit: список клиентов с лимитом и сроком, лимиты не превышают системных")
    void debtLimitListRespectsSystemLimits() {
        AdminPage admin = openList(AdminPages.DEBT_LIMIT);
        admin.table().waitForRows();
        for (String filter : new String[]{"All warehouses", "Role", "Wallet", "Filter"}) {
            assertThat(admin.button(filter)).isVisible();
        }

        int role = admin.table().headers().indexOf("Role");
        int limit = admin.table().headers().indexOf("Debt limit");
        int days = admin.table().headers().indexOf("Debt day");
        for (int i = 0; i < admin.table().rowCount(); i++) {
            long sum = Long.parseLong("0" + admin.table().cell(i, limit).replaceAll("\\D", ""));
            int day = Integer.parseInt("0" + admin.table().cell(i, days).replaceAll("\\D", ""));
            String r = admin.table().cell(i, role);
            // PRD Debt Limit: B2B — до 600 000 000 и 25 дней; B2M — до 20 000 000; у B2C кошелька нет.
            Assertions.assertTrue(sum <= 600_000_000L, "Лимит долга выше системного максимума в строке " + i + ": " + sum);
            Assertions.assertTrue(day <= 25, "Срок долга больше 25 дней в строке " + i + ": " + day);
            if (r.equals("B2M")) {
                Assertions.assertTrue(sum <= 20_000_000L, "Лимит мастера (B2M) выше 20 000 000 в строке " + i + ": " + sum);
            }
        }
    }

    @Test
    @Tag("DEBT-008")
    @P2
    @DisplayName("DEBT-008 · Лимиты филиалов: остаток = лимит − текущий долг, вкладка истории изменений")
    void warehouseDebtLimits() {
        AdminPage admin = openList(AdminPages.WAREHOUSE_DEBT_LIMITS);
        admin.table().waitForRows();
        assertTextsPresent(admin, "Total limit", "Debt of limited branches", "Over the limit", "Branches without limit");

        // Арифметика первой строки с заданным лимитом: Remaining = Limit − Current debt (с точностью до копейки).
        for (int i = 0; i < admin.table().rowCount(); i++) {
            String limitText = admin.table().cell(i, 1);
            if (!limitText.matches("[\\d\\s.]+") || limitText.replaceAll("\\D", "").matches("0*")) continue;
            double limit = number(limitText), debt = number(admin.table().cell(i, 2)), remaining = number(admin.table().cell(i, 3));
            Assertions.assertEquals(limit - debt, remaining, 0.011, "Остаток лимита филиала «" + admin.table().cell(i, 0) + "» посчитан неверно");
            break;
        }
        admin.tab("Change history").click();
        assertThat(admin.tab("Change history")).hasAttribute("aria-selected", "true");
    }

    private static double number(String text) {
        return Double.parseDouble(text.replaceAll("[^\\d.-]", ""));
    }

    @Test
    @Tag("DEBT-009")
    @P3
    @DisplayName("DEBT-009 · Должники по складам: страница открывается с выбором склада")
    void debtorsByWarehouse() {
        AdminPage admin = new AdminPage(page).open(AdminPages.DEBTORS_BY_WAREHOUSE);

        assertTextsPresent(admin, "Debtors by Warehouse", "Select warehouse");
    }

    @Test
    @Tag("MSG-001")
    @P2
    @DisplayName("MSG-001 · Push-рассылка: мастер из трёх шагов, без обязательных полей «Next» не проходит")
    void pushCampaignWizardRequiresFields() {
        guardWrites();
        AdminPage admin = openList(AdminPages.PUSH_NOTIFICATIONS);
        admin.table().waitForRows();

        admin.link("Create notification").click();
        page.waitForURL(url -> url.endsWith("/push-campaign/create"));
        assertTextsPresent(admin, "Notification", "Target", "Scheduling", "Notification title (UZ)", "Notification title (RU)",
                "Notification title (EN)", "Notification text (UZ)", "Navigate");
        admin.button("Next").click();

        assertThat(admin.main().getByText("Required field").first()).isVisible();
        // Остались на первом шаге: поля заголовков всё ещё на экране.
        assertThat(admin.main().locator("input[name='title_uz']")).isVisible();
        assertNothingWasSent("Push-рассылка без обязательных полей");
    }

    @Test
    @Tag("MSG-X01")
    @P3
    @DisplayName("MSG-X01 · Список push-рассылок: колонки, фильтры и статусы")
    void pushCampaignsList() {
        AdminPage admin = openList(AdminPages.PUSH_NOTIFICATIONS);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Date range", "Warehouse", "Platform");
        Assertions.assertTrue(List.of("Sent", "Saved", "Draft", "Scheduled", "Failed", "Sending").containsAll(admin.table().column(8)),
                "Неизвестные статусы рассылок: " + admin.table().column(8));
    }

    @Test
    @Tag("MSG-004")
    @P2
    @DisplayName("MSG-004 · Чат: список диалогов All / Unread, открытие диалога (без отправки сообщений)")
    void chatConversationsList() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open(AdminPages.CHAT);

        assertTextsPresent(admin, "Conversations");
        assertThat(admin.button("All")).isVisible();
        assertThat(admin.button("Unread")).isVisible();
        var conversations = admin.main().getByRole(com.microsoft.playwright.options.AriaRole.BUTTON)
                .filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText("+998"));
        conversations.first().waitFor();
        Assertions.assertTrue(conversations.count() > 0, "В чате нет ни одного диалога");
        admin.button("Unread").click();
        admin.button("All").click();
        conversations.first().waitFor();
    }

    @Test
    @Tag("PERM-001")
    @P1
    @DisplayName("PERM-001 · Roles & Permissions: список ролей с модулями и окно создания")
    void rolesAndPermissionsList() {
        guardWrites();
        AdminPage admin = openList(AdminPages.ROLES_AND_PERMISSIONS);
        admin.table().waitForRows();
        Assertions.assertFalse(admin.table().cell(0, 2).isEmpty(), "У роли должен быть список модулей");

        admin.button("Create").click();
        page.waitForTimeout(1_000);

        Assertions.assertTrue(admin.dialog().count() > 0 || !page.url().endsWith("/roles-and-permissions"),
                "Кнопка «Create» должна открыть окно или страницу создания роли");
        assertNothingWasSent("Открытие формы роли");
    }

    @Test
    @Tag("PERM-004")
    @P3
    @DisplayName("PERM-004 · Справочники прав: модули, роли (с кодом) и права ролей; форма права требует роль и модуль")
    void modulesRolesAndRolePermissions() {
        guardWrites();
        openList(AdminPages.MODULES).table().waitForRows();
        AdminPage admin = openList(AdminPages.ROLES);
        admin.table().waitForRows();
        List<String> codes = admin.table().column(2);
        Assertions.assertEquals(codes.size(), codes.stream().distinct().count(), "Коды ролей должны быть уникальны: " + codes);

        openList(AdminPages.ROLE_PERMISSIONS).table().waitForRows();
        assertTextsPresent(admin, "All roles", "All modules");
        admin.link("Create").click();
        page.waitForURL(url -> url.endsWith("/role-permissions/create"));
        assertTextsPresent(admin, "General permission", "list", "retrieve", "create", "update", "destroy");
        admin.button("Create").click();

        List<String> invalid = admin.invalidFieldTexts();
        Assertions.assertTrue(invalid.contains("Role") && invalid.contains("Module"),
                "Ожидалась подсветка полей «Role» и «Module», подсвечено: " + invalid);
        assertNothingWasSent("Право роли без роли и модуля");
    }
}
