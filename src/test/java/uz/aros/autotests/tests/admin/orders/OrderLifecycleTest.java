package uz.aros.autotests.tests.admin.orders;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.CreatesOrder;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.flows.TestOrders;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;
import uz.aros.autotests.pages.admin.OrderCardPage;
import uz.aros.autotests.pages.storefront.OrderDetailsPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Жизненный цикл заказа в админке: заказ с витрины → карточка → смена статусов, отмена с причиной, оплата, печать.
 *
 * <p><b>Данные.</b> Каждый тест сам оформляет на витрине СВОЙ заказ тестовым покупателем (TEST_USER_*): один дешёвый
 * товар, который лежит прямо в его магазине, наличные, самовывоз (см. {@link TestOrders}). Сразу после создания
 * регистрируется откат: незавершённый заказ отменяется, выполненный — возвращается на склад. Поэтому остатки
 * магазина после теста те же, что до него, а деньги и баллы меняются только у тестового аккаунта.
 *
 * <p>Все тесты класса помечены {@code @CreatesOrder}: в безопасный набор ({@code /safe}) они не входят.
 */
@Epic("Admin panel")
@Feature("Заказы")
@Tag("admin-orders")
@CreatesOrder
public class OrderLifecycleTest extends AdminUiTest {

    /** Оформляет на витрине заказ на 1 шт. дешёвого товара из магазина покупателя и регистрирует его откат. */
    private TestOrders.Placed placeTestOrder(long variantId) {
        String comment = autotestName("order");
        cleanup("корзина тестового покупателя", StorefrontApi::clearCart);
        TestOrders.Placed placed = TestOrders.placeOnStorefront(buyerPage(), variantId, 1, comment);
        cleanup("тестовый заказ #" + placed.orderId(), () -> TestOrders.undo(placed.orderId()));
        return placed;
    }

    private TestOrders.Placed placeTestOrder() {
        return placeTestOrder(TestOrders.cheapVariantInBuyerStore(1));
    }

    /** Считает запросы смены статуса — чтобы проверить «форма НЕ отправила запрос» без блокировки всех запросов. */
    private AtomicInteger countStatusRequests() {
        AtomicInteger count = new AtomicInteger();
        page.onRequest(r -> {
            if (r.method().equals("POST") && r.url().contains("/update-status/")) count.incrementAndGet();
        });
        return count;
    }

    @Test
    @Tag("ORD-002")
    @P1
    @DisplayName("ORD-002 · Заказ, оформленный мастером на витрине, появляется в админке с теми же данными")
    void storefrontOrderAppearsInAdmin() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        TestOrders.Placed placed = placeTestOrder(variant);

        AdminPage list = openList(AdminPages.ORDERS);
        list.table().waitForRows();
        Locator row = list.table().rows().filter(new Locator.FilterOptions().setHasText(String.valueOf(placed.orderId()))).first();
        assertThat(row).isVisible();
        assertThat(row).containsText(TestOrders.buyer().get("first_name").getAsString());

        row.getByRole(AriaRole.LINK).first().click();
        page.waitForURL(url -> url.endsWith("/orders/" + placed.orderId()));
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        assertTextsPresent(card, "Order detail #" + placed.orderId(), "(ID:" + variant + ")", placed.comment(),
                TestOrders.buyerWarehouseName());
        Assertions.assertEquals("created", card.checked("Order"), "Новый заказ должен быть в статусе Created");
        String payment = card.paymentBlock();
        Assertions.assertTrue(payment.contains("Payment method: Cash"), "Способ оплаты в карточке не «Cash»: " + payment);
        String orderPrice = payment.replaceAll(".*Order price:([^A-Za-z]*)UZS.*", "$1").replaceAll("\\D", "");
        Assertions.assertEquals(String.valueOf(placed.checkoutTotal()), orderPrice,
                "Сумма заказа в админке не совпадает с итогом на витрине. Блок оплаты: " + payment);
        assertTextsPresent(card, "Delivery method:", "Aros office");
    }

    @Test
    @Tag("ORD-004")
    @P1
    @DisplayName("ORD-004 · Смена статуса заказа Created → Completed сохраняется и видна клиенту на витрине")
    void orderStatusChangeIsSavedAndVisibleToClient() {
        TestOrders.Placed placed = placeTestOrder();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        // Самовывоз из магазина без перемещения: «Sent» и «Received» не нужны — из Created доступны Completed и Canceled.
        List<String> available = card.enabledOrderStatuses();
        Assertions.assertTrue(available.containsAll(List.of("completed", "canceled")),
                "Из Created должны быть доступны Completed и Canceled, доступны: " + available);

        card.chooseStatus("completed");
        Assertions.assertEquals(200, card.saveStatus(), "Сервер не принял смену статуса на Completed");

        card.open(placed.orderId());
        Assertions.assertEquals("completed", card.checked("Order"), "После перезагрузки статус заказа не Completed");
        Assertions.assertTrue(card.enabledOrderStatuses().isEmpty(),
                "Выполненный заказ не должен позволять менять статус, доступны: " + card.enabledOrderStatuses());
        JsonObject order = AdminApi.order(placed.orderId());
        Assertions.assertFalse(order.get("completed_at").isJsonNull(), "Время выполнения (completed_at) не сохранено");

        OrderDetailsPage client = new OrderDetailsPage(buyerPage()).open(placed.orderId());
        String status = client.status();
        Assertions.assertFalse(status.isBlank() || status.equalsIgnoreCase("Создан"),
                "Клиент на витрине должен видеть новый статус, а видит «" + status + "»");
    }

    @Test
    @Tag("ORD-005")
    @P1
    @DisplayName("ORD-005 · Отмена заказа: без причины нельзя, «Other» требует комментарий, товар возвращается на склад")
    void cancelOrderRequiresReasonAndReturnsStock() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        int stockBefore = StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId());
        TestOrders.Placed placed = placeTestOrder(variant);
        AtomicInteger sent = countStatusRequests();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        card.chooseStatus("canceled");
        card.saveButton().click();
        assertThat(card.cancelError()).hasText("A reason must be selected");

        card.chooseCancelReason("Other");
        card.saveButton().click();
        assertThat(card.cancelError()).hasText("A comment is required");
        Assertions.assertEquals(0, sent.get(), "Без причины/комментария форма не должна отправлять отмену на сервер");

        card.chooseCancelReason(TestOrders.CANCEL_REASON);
        Assertions.assertEquals(200, card.saveStatus(), "Сервер не принял отмену с причиной");

        card.open(placed.orderId());
        Assertions.assertEquals("canceled", card.checked("Order"), "После перезагрузки заказ не в статусе Canceled");
        assertTextsPresent(card, TestOrders.CANCEL_REASON);
        Assertions.assertEquals(stockBefore, StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId()),
                "После отмены товар должен вернуться на склад магазина");

        OrderDetailsPage client = new OrderDetailsPage(buyerPage()).open(placed.orderId());
        Assertions.assertEquals("Отменен", client.status(), "Клиент должен видеть статус «Отменен»");
        Assertions.assertEquals("Ошибка при оформлении заказа", client.cancelReason(), "Клиент должен видеть причину отмены");
    }

    @Test
    @Tag("ORD-006")
    @P2
    @DisplayName("ORD-006 · Отмена заказа с перемещением в статусе «Создан» отменяет и перемещение")
    void cancelOrderWithCreatedTransferCancelsTransfer() {
        long variant = StorefrontApi.cheapVariantOnlyElsewhere(TestOrders.buyerWarehouseId(), 5);
        TestOrders.Placed placed = placeTestOrder(variant);

        JsonObject order = AdminApi.order(placed.orderId());
        Assertions.assertTrue(order.has("transfer") && order.get("transfer").isJsonObject(),
                "Товара нет в магазине покупателя — заказ должен был создаться с перемещением: " + order.get("transfer"));
        long transferId = order.getAsJsonObject("transfer").get("id").getAsLong();
        Assertions.assertEquals("created", order.getAsJsonObject("transfer").get("status").getAsString());

        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());
        assertTextsPresent(card, "Transfer", "Show transfer detail (#" + transferId + ")");
        card.chooseStatus("canceled");
        card.chooseCancelReason(TestOrders.CANCEL_REASON);
        Assertions.assertEquals(200, card.saveStatus(), "Сервер не принял отмену заказа с перемещением");

        String transferStatus = AdminApi.get("v2/transfers/" + transferId + "/").json().get("status").getAsString();
        Assertions.assertEquals("canceled", transferStatus, "После отмены заказа перемещение «Создан» должно быть отменено");
    }

    @Test
    @Tag("ORD-007")
    @P2
    @Disabled("Нужен заказ с перемещением «В пути»: для этого склад-отправитель (реальный, «Asosiy ombor») должен собрать и "
            + "отправить товар, а «Принять» переносит реальный остаток между реальными складами — на общем staging не выполняем")
    @DisplayName("ORD-007 · Приём перемещения из карточки заказа")
    void acceptTransferFromOrderCard() {
    }

    @Test
    @Tag("ORD-008")
    @P2
    @DisplayName("ORD-008 · Статус оплаты наличного заказа не меняется вручную; при выполнении заказ отмечается оплаченным")
    void paymentStatusOfCashOrder() {
        TestOrders.Placed placed = placeTestOrder();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        Assertions.assertEquals("unpaid", card.checked("Payment"), "Новый наличный заказ должен быть Unpaid");
        Assertions.assertEquals(0, card.statusGroup("Payment").locator("[role=radio]:not([disabled])").count(),
                "Статус оплаты наличного заказа в карточке только для чтения");

        card.chooseStatus("completed");
        Assertions.assertEquals(200, card.saveStatus());
        JsonObject payment = AdminApi.order(placed.orderId()).getAsJsonObject("payment");
        Assertions.assertFalse(payment.get("paid_date").isJsonNull(), "После выполнения наличного заказа дата оплаты должна заполниться");

        card.open(placed.orderId());
        Assertions.assertEquals("paid", card.checked("Payment"),
                "Сервер записал оплату (" + payment.get("status") + "), а карточка показывает «" + card.checked("Payment") + "»");
        Assertions.assertEquals("Оплачено", new OrderDetailsPage(buyerPage()).open(placed.orderId()).paymentStatus(),
                "Клиент должен видеть статус оплаты «Оплачено»");
    }

    @Test
    @Tag("ORD-009")
    @P1
    @DisplayName("ORD-009 · Окно смены способа оплаты: текущий способ, новый способ, кнопка запроса")
    void changePaymentMethodDialog() {
        TestOrders.Placed placed = placeTestOrder();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        card.changePaymentButton().click();
        Locator dialog = card.dialog();
        assertThat(dialog).containsText("Order #" + placed.orderId());
        assertThat(dialog).containsText("CURRENT PAYMENT METHOD");
        assertThat(dialog).containsText("Cash");
        assertThat(dialog).containsText("NEW PAYMENT METHOD");
        Locator submit = dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Submit request"));
        assertThat(submit).isDisabled();
        // У тестового мастера кошелёк заблокирован, а баллов 0 — отправка запроса клиенту (push) здесь не выполняется:
        // проверяем, что без выбора нового способа запрос отправить нельзя.
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(dialog).isHidden();
    }

    @Test
    @Tag("ORD-010")
    @P2
    @Disabled("Нужен открытый запрос клиенту на смену оплаты (ORD-009 до конца): у тестового мастера кошелёк заблокирован "
            + "и 0 баллов, другого способа для запроса нет; открывать ему Hamyon — значит менять лимиты долга филиала")
    @DisplayName("ORD-010 · Защита при смене статуса с открытым запросом на смену оплаты")
    void statusChangeWithOpenPaymentRequest() {
    }

    @Test
    @Tag("ORD-011")
    @P2
    @DisplayName("ORD-011 · У отменённого заказа способ оплаты сменить нельзя")
    void paymentMethodLockedForClosedOrder() {
        TestOrders.Placed placed = placeTestOrder();
        Assertions.assertTrue(TestOrders.cancelViaApi(placed.orderId()).ok(), "Не удалось подготовить отменённый заказ");

        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());
        assertTextsPresent(card, "Payment method cannot be changed for this order");
        assertThat(card.changePaymentButton()).hasCount(0);
    }

    @Test
    @Tag("ORD-012")
    @Tag("known-defect")
    @P1
    @DisplayName("ORD-012 · Выполнение заказа начисляет клиенту 1% баллов («Point transactions»)")
    void completedOrderAccruesOnePercentPoints() {
        TestOrders.Placed placed = placeTestOrder();
        String before = TestOrders.buyer().get("cashback_balance").getAsString();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());
        card.chooseStatus("completed");
        Assertions.assertEquals(200, card.saveStatus());

        // Дефект 30.11.2026: за выполненные заказы тестового мастера (7 000 и 18 000 сум, наличные, самовывоз) баллы
        // не начисляются — в «Point transactions» по его телефону нет ни одной записи, баланс остаётся 0.
        long expected = Math.round(placed.checkoutTotal() * 0.01);
        String phone = TestOrders.buyer().get("username").getAsString().replaceAll("\\D", "");
        long deadline = System.currentTimeMillis() + 30_000;
        List<JsonObject> tx = List.of();
        while (System.currentTimeMillis() < deadline && tx.isEmpty()) {
            tx = AdminApi.get("cashback/v2/transactions/?search=" + phone + "&page_size=5").results().stream()
                    .filter(t -> t.get("created_datetime").getAsString().compareTo(AdminApi.order(placed.orderId()).get("created_datetime").getAsString()) >= 0)
                    .toList();
            if (tx.isEmpty()) page.waitForTimeout(2_000);
        }
        Assertions.assertFalse(tx.isEmpty(), "За выполненный заказ #" + placed.orderId() + " на " + placed.checkoutTotal()
                + " сум клиенту не начислены баллы (ожидалось ≈ " + expected + "; баланс до: " + before + ")");
        Assertions.assertEquals(expected, Math.round(Double.parseDouble(tx.get(0).get("amount").getAsString())),
                "Начислено не 1% от суммы заказа");
    }

    @Test
    @Tag("ORD-013")
    @P1
    @Disabled("Нужен Hamyon-заказ: у тестового мастера кошелёк заблокирован и лимит 0, а выполнение такого заказа создаёт "
            + "реальный долг и занимает лимит филиала (общий для всех продавцов филиала)")
    @DisplayName("ORD-013 · Выполнение Hamyon-заказа и лимит филиала")
    void walletOrderCompletionAndBranchLimit() {
    }

    @Test
    @Tag("ORD-014")
    @P3
    @DisplayName("ORD-014 · Печать заказа: чек с номером, клиентом, товарами и суммой")
    void printOrderCheck() {
        TestOrders.Placed placed = placeTestOrder();
        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());

        Locator check = card.openPrintCheck();
        assertThat(check).containsText("Id: #" + placed.orderId());
        assertThat(check).containsText(TestOrders.buyer().get("username").getAsString());
        assertThat(check).containsText("(ID: " + placed.variantId() + ")");
        assertThat(check).containsText("Total price");
        assertThat(check.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Print").setExact(true))).isVisible();
    }

    @Test
    @Tag("ORD-X02")
    @Tag("known-defect")
    @P3
    @DisplayName("ORD-X02 · Чек заказа выводится на языке интерфейса (английском), а не на узбекском")
    void printCheckFollowsInterfaceLanguage() {
        TestOrders.Placed placed = placeTestOrder();
        Locator check = new OrderCardPage(page).open(placed.orderId()).openPrintCheck();

        // Дефект 30.11.2026: при английском интерфейсе в чеке «Payment method: Naqd», «Delivery method: Aros ofisigacha».
        assertThat(check).containsText("Payment method: Cash");
    }
}
