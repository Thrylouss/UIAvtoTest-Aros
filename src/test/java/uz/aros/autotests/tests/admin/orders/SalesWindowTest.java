package uz.aros.autotests.tests.admin.orders;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.CreatesOrder;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.WritesData;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.flows.TestOrders;
import uz.aros.autotests.pages.admin.SalesWindowPage;
import uz.aros.autotests.pages.storefront.SpecialOrdersPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * «Окно продаж» (Orders → Sales window): документ-предложение тестовому покупателю.
 *
 * <p><b>Данные.</b> Документы создаются только на тестового покупателя (TEST_USER_*, он же мастер на витрине) и только
 * с дешёвым товаром из его магазина. «Save» резервирует товар, поэтому каждый документ сразу после создания получает
 * шаг уборки «отменить документ» (резерв снимается). Если клиент подтвердил документ (SW-004), создаётся обычный заказ —
 * он тоже отменяется в конце.
 *
 * <p>Подготовка «документ уже сохранён / отправлен» для тестов, которые проверяют следующий шаг, делается через API
 * (так же, как его делает сам фронтенд); проверяемый шаг — всегда через интерфейс.
 */
@Epic("Admin panel")
@Feature("Заказы")
@Tag("admin-orders")
@WritesData
public class SalesWindowTest extends AdminUiTest {

    // ------------------------------------------------------------------ подготовка и уборка

    /** Создаёт через API сохранённый документ на тестового покупателя и регистрирует его отмену. */
    private long savedDocument(long variantId, String sendType) {
        AdminApi.Response r = AdminApi.post("sales-window/", Map.of(
                "customer", TestOrders.buyerId(), "warehouse", TestOrders.buyerWarehouseId(), "send_type", sendType,
                "items", List.of(Map.of("product_variant", variantId, "quantity", 1))));
        Assertions.assertEquals(201, r.status(), "Не удалось подготовить документ окна продаж: " + r);
        long id = r.json().get("id").getAsLong();
        registerCancel(id);
        return id;
    }

    private void registerCancel(long id) {
        cleanup("документ окна продаж #" + id, () -> {
            String status = status(id);
            if (status.equals("sent")) {
                // Отправленный документ админка отменить не даёт («Object status can not be updated») — сначала клиент
                // от него отказывается (кнопка «Возврат» на витрине), а возвращённый документ уже можно отменить.
                AdminApi.Response declined = StorefrontApi.post("sales-window/" + id + "/return/", null);
                if (!declined.ok()) throw new IllegalStateException("клиент не смог вернуть документ: " + declined);
                status = status(id);
            }
            if (!status.equals("cancelled") && !status.equals("received")) {
                AdminApi.Response r = AdminApi.patch("sales-window/" + id + "/", Map.of("status", "cancelled"));
                if (!r.ok()) throw new IllegalStateException(r.toString());
            }
        });
    }

    private static String status(long id) {
        JsonObject doc = AdminApi.get("sales-window/" + id + "/").json();
        return doc.has("status") ? doc.get("status").getAsString() : "?";
    }

    private static String phoneDigits() {
        return TestOrders.buyer().get("username").getAsString().replaceAll("\\D", "");
    }

    // ------------------------------------------------------------------ тесты

    @Test
    @Tag("SW-002")
    @P1
    @DisplayName("SW-002 · Создание документа окна продаж: товар резервируется, после «Send» документ виден клиенту")
    void createSaveAndSendDocument() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        SalesWindowPage sw = new SalesWindowPage(page).openCreate();

        sw.chooseCustomer(phoneDigits(), TestOrders.buyerId());
        assertThat(sw.main()).containsText(TestOrders.buyerWarehouseName());
        sw.chooseSaleType("Select sale type", "Handed over");
        sw.addProduct(variant, 1);
        int availableBefore = sw.available(sw.lastRow());
        long id = sw.saveNew();
        registerCancel(id);

        sw.openDocument(id);
        Assertions.assertEquals(availableBefore - 1, sw.inWarehouse(sw.lastRow()),
                "После «Save» товар должен быть зарезервирован: «In warehouse» = свободный остаток − 1");
        Assertions.assertEquals("saved", status(id));

        Assertions.assertEquals(200, sw.pressAndWait("Send"), "Сервер не принял отправку документа");
        Locator row = sw.listRow(id);
        Assertions.assertEquals("Sent", sw.listCell(row, "Status"));
        Assertions.assertFalse(sw.listCell(row, "Sent date").isBlank(), "У отправленного документа должна быть дата отправки");

        SpecialOrdersPage client = new SpecialOrdersPage(buyerPage()).open();
        assertThat(client.document(id)).isVisible();
    }

    @Test
    @Tag("SW-003")
    @P2
    @DisplayName("SW-003 · Количество в документе нельзя поставить больше доступного остатка")
    void quantityIsLimitedByAvailableStock() {
        guardWrites();
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        SalesWindowPage sw = new SalesWindowPage(page).openCreate();
        sw.chooseCustomer(phoneDigits(), TestOrders.buyerId());
        sw.chooseSaleType("Select sale type", "Handed over");
        sw.addProduct(variant, 1);
        int available = sw.available(sw.lastRow());

        sw.quantityInput(sw.lastRow()).fill(String.valueOf(available + 50));

        assertThat(sw.quantityInput(sw.lastRow())).hasValue(String.valueOf(available));
        assertNothingWasSent("Ввод количества в документ окна продаж");
    }

    @Test
    @Tag("SW-004")
    @Tag("E2E-005")
    @P1
    @CreatesOrder
    @DisplayName("SW-004 · Подтверждение документа клиентом на витрине создаёт заказ, документ — «Received»")
    void clientConfirmationCreatesOrder() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        long id = savedDocument(variant, "handed_over");
        SalesWindowPage sw = new SalesWindowPage(page).openDocument(id);
        Assertions.assertEquals(200, sw.pressAndWait("Send"));

        SpecialOrdersPage client = new SpecialOrdersPage(buyerPage()).openDocument(id);
        com.microsoft.playwright.Response confirm = buyerPage().waitForResponse(
                r -> r.url().contains("/sales-window/" + id + "/confirm/"),
                new com.microsoft.playwright.Page.WaitForResponseOptions().setTimeout(30_000), () -> client.confirmButton().click());
        Assertions.assertEquals(200, confirm.status(), "Витрина не приняла подтверждение документа: " + confirm.text());
        long orderId = com.google.gson.JsonParser.parseString(confirm.text()).getAsJsonObject().get("order_id").getAsLong();
        cleanup("заказ #" + orderId + " из окна продаж", () -> TestOrders.undo(orderId));
        assertThat(buyerPage().getByText("Ваш заказ принят").first()).isVisible();

        Locator row = sw.listRow(id);
        Assertions.assertEquals("Received", sw.listCell(row, "Status"), "После подтверждения клиентом документ — «Received»");
        Assertions.assertFalse(sw.listCell(row, "Received date").isBlank());
        JsonObject order = AdminApi.order(orderId);
        Assertions.assertEquals(TestOrders.buyerId(), order.getAsJsonObject("user").get("id").getAsLong());
        Assertions.assertEquals("created", order.get("status").getAsString(), "Из окна продаж должен появиться обычный заказ «Created»");
        Assertions.assertTrue(order.toString().contains("\"id\":" + variant) || order.toString().contains("(ID:" + variant),
                "В заказе должен быть товар из документа (" + variant + ")");
    }

    @Test
    @Tag("SW-005")
    @P1
    @DisplayName("SW-005 · Отмена документа окна продаж снимает резерв товара")
    void cancelDocumentReturnsReserve() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        int before = StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId());
        long id = savedDocument(variant, "handed_over");

        SalesWindowPage sw = new SalesWindowPage(page).openDocument(id);
        Assertions.assertEquals(200, sw.pressAndWait("Cancel"), "Сервер не принял отмену документа");

        Assertions.assertEquals("cancelled", status(id));
        Assertions.assertEquals("Cancelled", sw.listCell(sw.listRow(id), "Status"));
        Assertions.assertEquals(before, StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId()),
                "После отмены документа резерв должен вернуться в остаток магазина");
    }

    @Test
    @Tag("SW-006")
    @P3
    @DisplayName("SW-006 · Отправленное «Offered» идёт с таймером автовозврата, «Handed over» — без таймера")
    void offeredDocumentHasTimer() {
        long variant = TestOrders.cheapVariantInBuyerStore(2);
        long offered = savedDocument(variant, "offered");
        long handed = savedDocument(variant, "handed_over");
        Assertions.assertTrue(AdminApi.patch("sales-window/" + offered + "/", Map.of("status", "sent")).ok());
        Assertions.assertTrue(AdminApi.patch("sales-window/" + handed + "/", Map.of("status", "sent")).ok());

        SalesWindowPage sw = new SalesWindowPage(page);
        String timer = sw.listCell(sw.listRow(offered), "Timer");
        Assertions.assertTrue(timer.matches(".*\\d.*"), "У отправленного «Offered» должен идти таймер, а в колонке: «" + timer + "»");
        Assertions.assertEquals("No timer", sw.listCell(sw.listRow(handed), "Timer"));
        // Сам автовозврат по истечении таймера не ждём: таймер длится часами (см. отчёт — проверяется вручную).
    }

    @Test
    @Tag("SW-007")
    @P3
    @DisplayName("SW-007 · Тип продажи сохранённого документа меняется (Handed over ↔ Offered), у отменённого — нет")
    void saleTypeCanBeChangedUntilCancelled() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        long id = savedDocument(variant, "handed_over");
        SalesWindowPage sw = new SalesWindowPage(page).openDocument(id);

        sw.chooseSaleType("Handed over", "Offered");
        Assertions.assertEquals(200, sw.pressAndWait("Save"));
        Locator row = sw.listRow(id);
        Assertions.assertEquals("Offered", sw.listCell(row, "Type"));
        Assertions.assertNotEquals("No timer", sw.listCell(row, "Timer"), "У «Offered» колонка таймера не должна говорить «No timer»");

        Assertions.assertTrue(AdminApi.patch("sales-window/" + id + "/", Map.of("status", "cancelled")).ok());
        sw.openDocument(id);
        assertThat(sw.button("Save")).isDisabled();
        assertThat(sw.button("Send")).isDisabled();
        assertThat(sw.main().locator("input[role=combobox]").nth(2)).isDisabled();
    }

    @Test
    @Tag("SW-X02")
    @Tag("known-defect")
    @P3
    @DisplayName("SW-X02 · Статус сохранённого документа подписан словом, а не ключом перевода «order.table.saved»")
    void savedStatusLabelIsTranslated() {
        long id = savedDocument(TestOrders.cheapVariantInBuyerStore(1), "handed_over");
        SalesWindowPage sw = new SalesWindowPage(page).openDocument(id);

        // Дефект 30.11.2026: рядом с «Total» выводится сырой ключ «order.table.saved» вместо «Saved».
        String label = sw.statusLabel();
        Assertions.assertFalse(label.contains("order.table."), "Вместо статуса выведен ключ перевода: «" + label + "»");
    }
}
