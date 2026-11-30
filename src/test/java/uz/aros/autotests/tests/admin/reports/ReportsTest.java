package uz.aros.autotests.tests.admin.reports;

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
 * Раздел «Reports». Отчёты только читают данные, поэтому формы открываются без риска; тяжёлые отчёты
 * (материальный, прибыль, MML) здесь НЕ формируются — они считаются минутами и нагружают staging,
 * а сверку сумм всё равно делает человек. Проверяется, что форма отчёта на месте и не даёт запустить
 * расчёт без обязательных параметров.
 */
@Epic("Admin panel")
@Feature("Отчёты")
@Tag("admin-reports")
public class ReportsTest extends AdminUiTest {

    @Test
    @Tag("REP-001")
    @P2
    @DisplayName("REP-001 · «Clients' order»: форма отчёта, без периода «Generate» недоступна")
    void clientsOrderReportForm() {
        AdminPage admin = new AdminPage(page).open(AdminPages.REPORT_CLIENT_ORDERS);

        assertTextsPresent(admin, "Select a date range", "Warehouse");
        assertThat(admin.button("Generate")).isDisabled();
    }

    @Test
    @Tag("REP-002")
    @P2
    @DisplayName("REP-002 · История товара: товар обязателен — без него «Filter» недоступна")
    void productHistoryRequiresProduct() {
        AdminPage admin = new AdminPage(page).open(AdminPages.REPORT_PRODUCT_HISTORY);

        assertTextsPresent(admin, "Select a date range", "Warehouse", "Product *");
        assertThat(admin.button("Filter")).isDisabled();
    }

    @Test
    @Tag("REP-X01")
    @P2
    @DisplayName("REP-X01 · Формы отчётов Material / Profit / MML открываются с параметрами и кнопкой «Generate»")
    void heavyReportFormsOpen() {
        AdminPage admin = new AdminPage(page);
        for (AdminPages report : new AdminPages[]{AdminPages.REPORT_MATERIAL, AdminPages.REPORT_PROFIT, AdminPages.REPORT_MML}) {
            admin.open(report);
            assertTextsPresent(admin, "Select a date range", "Warehouse");
            assertThat(admin.button("Generate")).isVisible();
        }
        // У MML два вида отчёта (REP-005): обычный и сводный.
        assertTextsPresent(admin, "Report type", "Regular MML", "Summary");
    }

    @Test
    @Tag("REP-006")
    @P3
    @DisplayName("REP-006 · Коэффициент сезона: таблица складов, сводка и вкладка истории изменений")
    void seasonCoefficientPage() {
        AdminPage admin = openList(AdminPages.REPORT_SEASON);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Season coefficient", "Different from 100%", "Average value");
        assertThat(admin.button("Set season")).isVisible();
        Assertions.assertTrue(admin.table().column(1).stream().allMatch(v -> v.matches("\\d+%.*")),
                "В колонке «Current value» ожидались проценты");
        admin.tab("Change history").click();
        assertThat(admin.tab("Change history")).hasAttribute("aria-selected", "true");
    }

    @Test
    @Tag("REP-007")
    @P3
    @DisplayName("REP-007 · Цикл заказа: список циклов с окном, статусом и кнопками Download / Upload")
    void orderCycleList() {
        AdminPage admin = openList(AdminPages.REPORT_ZAKAS_CYCLE);
        admin.table().waitForRows();

        assertColumns(admin, List.of("Days open", "Requests without product", "Special orders", "Latest upload"));
        assertThat(admin.button("Download")).isVisible();
        assertThat(admin.button("Upload")).isVisible();
    }

    @Test
    @Tag("REP-008")
    @P2
    @Smoke
    @DisplayName("REP-008 · Отчёт должников: дата, строка итогов, колонки просрочки и сводка лимита")
    void debtorsReport() {
        AdminPage admin = openList(AdminPages.REPORT_DEBTORS);
        admin.table().waitForRows();

        Assertions.assertTrue(page.url().contains("report_date="), "Отчёт должников должен открываться с датой в адресе");
        assertColumns(admin, List.of("Debt", "Overdue", "Clean debt", "Total", "1-10", "11-20", "21-30", "31-45", "45+"));
        assertTextsPresent(admin, "Limit total", "Remaining limit");
        Assertions.assertTrue(admin.table().firstRowText().startsWith("Total"), "Первая строка отчёта должников — итоговая («Total»)");
        assertThat(admin.button("Filter")).isVisible();
    }

    @Test
    @Tag("REP-009")
    @P3
    @DisplayName("REP-009 · История пользователя: форма с датой и выбором пользователя")
    void userHistoryForm() {
        AdminPage admin = new AdminPage(page).open(AdminPages.REPORT_USER_HISTORY);

        assertTextsPresent(admin, "Date", "User", "Select user");
        assertThat(admin.button("Filter")).isVisible();
    }

    @Test
    @Tag("REP-010")
    @P2
    @DisplayName("REP-010 · Отчёт кассы: блоки по складам, способы оплаты, операции кошелька и «Information»")
    void cashierReport() {
        AdminPage admin = new AdminPage(page).open(AdminPages.REPORT_CASHIER);

        assertTextsPresent(admin, "Cashier report", "Select a date range", "Warehouse", "Total sales", "Completed sales",
                "Total returns", "Cash desk income (by payment method)", "Cash", "Click", "Terminal",
                "Pending vs completed payments", "Wallet operations");
        assertThat(admin.button("Filter")).isVisible();
        admin.button("Information").click();
        assertThat(admin.dialog().or(page.getByRole(com.microsoft.playwright.options.AriaRole.TOOLTIP)).first()).isVisible();
    }

    @Test
    @Tag("REP-X02")
    @P3
    @DisplayName("REP-X02 · Отчёт по скидкам: фильтры, проценты по группам и пустая таблица до «Calculate»")
    void discountReportForm() {
        AdminPage admin = openList(AdminPages.REPORT_DISCOUNT);

        assertColumns(admin, List.of("Product", "Category", "Brand", "Manufacturer", "Stock (pcs)", "Days without sale",
                "Cost price", "Discount %", "Excess value", "Status"));
        assertTextsPresent(admin, "Promo status", "Reorder status", "Dead", "Frozen 365+", "Frozen 180-365",
                "Choose the filters and press \"Calculate\"");
        assertThat(admin.button("Calculate")).isVisible();
    }

    @Test
    @Tag("REP-X03")
    @P3
    @DisplayName("REP-X03 · Отчёты цикла заказа: 8 вкладок и показатели обзора")
    void orderCycleReportsTabs() {
        AdminPage admin = new AdminPage(page).open(AdminPages.REPORT_ZAKAS_CYCLE_REPORTS);

        admin.tab("01 Overview").waitFor();
        Assertions.assertEquals(8, admin.main().getByRole(com.microsoft.playwright.options.AriaRole.TAB).count(),
                "Ожидалось 8 вкладок отчётов цикла заказа");
        assertTextsPresent(admin, "On time, %", "Completeness, %", "Late rows");
        admin.tab("02 Supplier rating").click();
        assertThat(admin.tab("02 Supplier rating")).hasAttribute("aria-selected", "true");
    }
}
