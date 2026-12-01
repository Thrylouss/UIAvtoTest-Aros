package uz.aros.autotests.tests.admin.dashboard;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminDashboardPage;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Главная страница админки (Dashboard): блоки лимита филиалов, кассы и рейтинга. Только чтение. */
@Epic("Admin panel")
@Feature("Главная (Dashboard)")
@Tag("admin-dashboard")
public class DashboardTest extends AdminUiTest {

    @Test
    @Tag("DASH-001")
    @P2
    @Smoke
    @DisplayName("DASH-001 · Блок «Branch debt limit»: карточки сводки, вкладки филиалов, «Go to list»")
    void branchDebtLimitBlock() {
        AdminDashboardPage dashboard = new AdminDashboardPage(page).open();

        assertThat(dashboard.heading("Branch debt limit")).isVisible();
        assertTextsPresent(dashboard, "Total limit", "Debt of limited branches", "Over the limit", "Near the limit",
                "Branches without limit", "Limit", "Current debt", "Remaining");
        Assertions.assertTrue(dashboard.warehouseTabs().count() > 1, "Ожидались вкладки филиалов в блоке лимита");

        // Переключение вкладки филиала не ломает блок: показатели филиала остаются на экране.
        dashboard.warehouseTabs().nth(1).click();
        assertThat(dashboard.warehouseTabs().nth(1)).hasAttribute("aria-selected", "true");
        assertThat(dashboard.heading("Current debt")).isVisible();

        dashboard.goToDebtLimitsLink().click();
        page.waitForURL(url -> url.contains("/debt/warehouse-debt-limits"));
    }

    @Test
    @Tag("DASH-002")
    @P2
    @DisplayName("DASH-002 · Блок «Cashier Report»: показатели кассы и кнопка «Refresh»")
    void cashierReportBlock() {
        AdminDashboardPage dashboard = new AdminDashboardPage(page).open();

        assertThat(dashboard.heading("Cashier Report")).isVisible();
        // Диаграммы «Pending vs completed payments» и «Wallet operations» к 01.12.2026 из блока убраны (их нет даже у
        // складов с продажами) — проверяем показатели, которые остались.
        assertTextsPresent(dashboard, "Total sales", "Total incomplete sales", "Total returns", "Submit to cashier");
        assertThat(dashboard.refreshButton()).isVisible();

        // «Refresh» только ЧИТАЕТ отчёт (GET) — нажимаем и убеждаемся, что блок остался на месте и без ошибки.
        dashboard.refreshButton().click();
        assertThat(dashboard.heading("Total sales")).isVisible();
        assertThat(dashboard.refreshButton()).isEnabled(new com.microsoft.playwright.assertions.LocatorAssertions.IsEnabledOptions().setTimeout(30_000));
    }

    @Test
    @Tag("DASH-003")
    @P3
    @DisplayName("DASH-003 · Блок рейтинга обслуживания филиалов отображается и переключает период")
    void serviceRatingBlock() {
        AdminDashboardPage dashboard = new AdminDashboardPage(page).open();

        assertTextsPresent(dashboard, "Branch service rating", "Average score", "Ratings count");
        dashboard.button("30 days").click();
        assertTextsPresent(dashboard, "Branch service rating", "Average score");
    }
}
