package uz.aros.autotests.tests.admin.orders;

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
 * Раздел «Orders»: заказы, окно продаж, возвраты.
 *
 * <p><b>Только чтение.</b> Смена статуса заказа, отмена, возврат и отправка документа клиенту меняют
 * остатки, деньги и уведомляют реальных людей на общем staging — такие сценарии здесь не выполняются
 * (см. отчёт: что не автоматизировано и почему).
 */
@Epic("Admin panel")
@Feature("Заказы")
@Tag("admin-orders")
public class OrdersAdminTest extends AdminUiTest {

    @Test
    @Tag("ORD-001")
    @P1
    @Smoke
    @DisplayName("ORD-001 · Список заказов: колонки, фильтры, новые заказы сверху")
    void ordersListColumnsFiltersAndOrder() {
        AdminPage admin = openList(AdminPages.ORDERS);
        admin.table().waitForRows();

        assertColumns(admin, List.of("Client comment", "Seller comment", "Controller comment"));
        assertTextsPresent(admin, "Select a date range", "Select warehouse", "Select user", "Select status",
                "Select payment method", "Select delivery method", "Select order source");
        assertThat(admin.button("Filter")).isVisible();

        List<Long> ids = admin.table().column(0).stream().map(Long::parseLong).toList();
        for (int i = 1; i < ids.size(); i++) {
            Assertions.assertTrue(ids.get(i - 1) > ids.get(i), "Заказы должны идти от новых к старым, а порядок такой: " + ids);
        }
    }

    @Test
    @Tag("ORD-003")
    @P1
    @Smoke
    @DisplayName("ORD-003 · Карточка заказа: блоки оплаты, заказа и доставки, статусы и таблица товаров")
    void orderCardShowsAllBlocks() {
        AdminPage admin = openList(AdminPages.ORDERS);
        admin.table().waitForRows();
        String id = admin.table().cell(0, 0);

        admin.table().rows().first().getByRole(com.microsoft.playwright.options.AriaRole.LINK).first().click();

        page.waitForURL(url -> url.endsWith("/orders/" + id));
        assertTextsPresent(admin, "Order detail #" + id, "PAYMENT", "ORDER", "DELIVERY", "Internal comments",
                "Created", "Sent", "Received", "Completed", "Canceled", "Paid", "Unpaid");
        assertColumns(admin, List.of("Id", "Name", "Category", "Quantity", "Remaining", "Price uzs", "Returned", "Attributes", "Created date"));
        Assertions.assertTrue(admin.table().rowCount() > 0, "В карточке заказа нет ни одного товара");
        assertThat(admin.button("Print")).isVisible();
        assertThat(admin.button("Save")).isVisible();
    }

    @Test
    @Tag("ORD-X01")
    @P1
    @DisplayName("ORD-X01 · Фильтр заказов по статусу «Completed» оставляет только выполненные заказы")
    void ordersFilterByStatus() {
        AdminPage admin = openList(AdminPages.ORDERS);
        admin.table().waitForRows();
        int statusColumn = admin.table().headers().indexOf("Status");

        page.navigate(page.url().replaceAll("[?].*", "") + "?page=1&page_size=10&status=completed");
        admin.table().waitForRows();
        List<String> viaUrl = admin.table().column(statusColumn);
        // Фильтр в адресе может называться иначе — тогда выбираем статус через выпадающий список на странице.
        if (!viaUrl.stream().allMatch("Completed"::equals)) {
            admin.open(AdminPages.ORDERS).table().waitForRows();
            admin.main().getByText("Select status").locator("xpath=following::*[@role='combobox' or self::button][1]").click();
            page.getByRole(com.microsoft.playwright.options.AriaRole.OPTION,
                    new com.microsoft.playwright.Page.GetByRoleOptions().setName("Completed").setExact(true)).click();
            page.keyboard().press("Escape");
            admin.button("Filter").click();
            page.waitForCondition(() -> admin.table().rowCount() > 0
                            && admin.table().column(statusColumn).stream().allMatch("Completed"::equals),
                    new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
        }
    }

    @Test
    @Tag("SW-001")
    @P2
    @DisplayName("SW-001 · Окно продаж: колонки списка и фильтры")
    void salesWindowList() {
        AdminPage admin = openList(AdminPages.SALES_WINDOW);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Select a date range", "Select warehouse", "Status", "Select sale type");
        assertThat(admin.button("Filter")).isVisible();
        assertThat(admin.link("Create")).isVisible();
    }

    @Test
    @Tag("SW-X01")
    @P1
    @DisplayName("SW-X01 · Пустой документ окна продаж нельзя сохранить и отправить клиенту")
    void emptySalesWindowDocumentCannotBeSent() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/orders/sales-window-list/create");

        assertTextsPresent(admin, "Select user", "Select warehouse", "Select sale type", "Payment method", "Customer's choice");
        assertColumns(admin, List.of("Product variant", "In warehouse", "Available quantity", "Quantity", "Price", "Total price"));
        assertThat(admin.button("Save")).isDisabled();
        assertThat(admin.button("Send")).isDisabled();
        assertNothingWasSent("Пустой документ окна продаж");
    }

    @Test
    @Tag("RET-001")
    @P2
    @DisplayName("RET-001 · Возвраты: колонки списка и фильтры")
    void returnsList() {
        AdminPage admin = openList(AdminPages.RETURN_PRODUCTS);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Date range", "Warehouse", "Product variant");
        assertThat(admin.link("Create")).isVisible();
    }

    @Test
    @Tag("RET-X01")
    @P1
    @DisplayName("RET-X01 · Возврат нельзя оформить, пока не выбран клиент и строки заказа")
    void returnRequiresCustomerAndLines() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/orders/return-products/create");

        assertTextsPresent(admin, "Select Customer", "No results found");
        assertColumns(admin, List.of("Product name", "Warehouse", "Broken return", "Working return", "Quantity", "Payment method", "Price", "Total price"));
        assertThat(admin.button("Return")).isDisabled();
        assertNothingWasSent("Пустой возврат");
    }
}
