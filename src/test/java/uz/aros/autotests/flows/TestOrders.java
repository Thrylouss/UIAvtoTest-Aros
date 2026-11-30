package uz.aros.autotests.flows;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.storefront.CartPage;
import uz.aros.autotests.pages.storefront.CheckoutPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Тестовые заказы для сценариев админки: оформить на витрине → найти номер → в конце откатить.
 *
 * <p><b>Как создаётся заказ.</b> Ровно как это делает покупатель: корзина → «Оформить» → «Оформить заказ»
 * (наличные, самовывоз из своего магазина — так витрина предлагает по умолчанию). Только подготовка корзины идёт
 * через API витрины ({@link StorefrontApi}): очистить и положить ОДИН заранее подобранный товар. Товар подбирается
 * самый дешёвый из тех, что лежат прямо в магазине тестового покупателя, — тогда заказ не создаёт перемещения
 * с других складов и не трогает чужие остатки.
 *
 * <p><b>Как откатывается.</b> {@link #undo(long)} смотрит на статус заказа: незавершённый — отменяет (товар возвращается
 * на склад), выполненный — оформляет возврат исправного товара (товар тоже возвращается на склад). Тест регистрирует
 * откат через {@code cleanup(...)} сразу после создания заказа, поэтому он выполнится даже при падении теста.
 *
 * <p>Пользователь разрешил создавать на staging реальные тестовые заказы тестовым аккаунтом при условии отмены;
 * такие тесты помечаются {@code @CreatesOrder} и не входят в безопасный набор {@code /safe}.
 */
public final class TestOrders {

    private static final Logger log = LoggerFactory.getLogger("QA");

    /** Причина отмены, которой тесты отменяют свои заказы: «Ошибка при оформлении заказа». */
    public static final String CANCEL_REASON = "Error while processing the order";
    private static final int CANCEL_REASON_ID = 9;
    private static final int CASH_PAYMENT_ID = 1;

    private TestOrders() {
    }

    /** Заказ, оформленный тестом. */
    public record Placed(long orderId, long variantId, int quantity, long warehouseId, String comment, long checkoutTotal) {
    }

    private static volatile JsonObject buyer;

    /** Тестовый покупатель из админки: id, телефон, магазин (warehouse_id), роль. */
    public static synchronized JsonObject buyer() {
        if (buyer == null) {
            String digits = EnvConfig.testUserPhone().replaceAll("\\D", "");
            List<JsonObject> found = AdminApi.get("users/v2/user/?search=" + digits.substring(Math.max(0, digits.length() - 9))).results();
            buyer = found.stream().filter(u -> u.get("username").getAsString().replaceAll("\\D", "").equals(digits)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Тестовый покупатель " + digits + " не найден в админке"));
        }
        return buyer;
    }

    public static long buyerId() {
        return buyer().get("id").getAsLong();
    }

    /** Магазин тестового покупателя (склад, из которого витрина собирает его заказы). */
    public static long buyerWarehouseId() {
        return buyer().get("warehouse_id").getAsLong();
    }

    /** Название магазина покупателя на английском (как его пишет админка). */
    public static String buyerWarehouseName() {
        JsonObject w = AdminApi.get("products/warehouses/" + buyerWarehouseId() + "/").json();
        return w.has("name_en") ? w.get("name_en").getAsString() : w.get("name").getAsString();
    }

    /** Дешёвый товар, которого в магазине покупателя заведомо хватает на {@code quantity} штук с запасом. */
    public static long cheapVariantInBuyerStore(int quantity) {
        return StorefrontApi.cheapVariantInStock(buyerWarehouseId(), Math.max(5, quantity + 3));
    }

    /**
     * Оформляет заказ на витрине через интерфейс (вкладка покупателя {@code buyer}) и возвращает его номер.
     *
     * @param comment уникальный комментарий к заказу — по нему заказ находится в админке («AUTOTEST …»)
     */
    @Step("Оформить заказ на витрине: вариант {variantId} × {quantity}")
    public static Placed placeOnStorefront(Page buyerPage, long variantId, int quantity, String comment) {
        long total = 0;
        for (int attempt = 1; attempt <= 2; attempt++) {
            StorefrontApi.clearCart();
            StorefrontApi.addToCart(variantId, quantity);
            CheckoutPage checkout = new CartPage(buyerPage).open().proceedToCheckout();
            total = checkout.total();
            checkout.commentField().fill(comment);
            checkout.placeOrder();
            try {
                assertThat(buyerPage.getByText("Ваш заказ принят").first())
                        .isVisible(new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
                break;
            } catch (AssertionError notPlaced) {
                // Витрина иногда не отвечает на первое нажатие (ограничение частоты запросов, 429). Если заказ всё же
                // создался — он найдётся ниже; если нет — пробуем оформить ещё раз, иначе сдаёмся с понятной ошибкой.
                if (findOrderByComment(comment, 5_000) > 0) break;
                if (attempt == 2) {
                    throw new AssertionError("Витрина не подтвердила заказ («Ваш заказ принят» не появилось) и в админке его нет. "
                            + "Адрес: " + buyerPage.url(), notPlaced);
                }
                log.warn("Витрина не подтвердила заказ, пробую оформить ещё раз…");
            }
        }

        long orderId = findOrderByComment(comment);
        log.info("🛒 Создан тестовый заказ #{} (вариант {} × {})", orderId, variantId, quantity);
        return new Placed(orderId, variantId, quantity, buyerWarehouseId(), comment, total);
    }

    /** Номер свежего заказа тестового покупателя с этим комментарием (заказ появляется в админке не мгновенно). */
    public static long findOrderByComment(String comment) {
        long id = findOrderByComment(comment, 20_000);
        if (id < 0) {
            throw new AssertionError("Заказ с комментарием «" + comment + "» не появился в админке за 20 секунд");
        }
        return id;
    }

    /** То же, но без падения: {@code -1}, если заказ так и не нашёлся за {@code timeoutMs}. */
    public static long findOrderByComment(String comment, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            for (JsonObject o : AdminApi.get("orders/?page_size=30").results()) {
                JsonElement c = o.get("client_comment");
                if (o.getAsJsonObject("user").get("id").getAsLong() == buyerId()
                        && c != null && !c.isJsonNull() && comment.equals(c.getAsString())) {
                    return o.get("id").getAsLong();
                }
            }
            sleep(1_000);
        }
        return -1;
    }

    // ------------------------------------------------------------------ откат

    /** Перевести заказ в «Completed» через API (подготовка для тестов возврата; сама смена статуса в UI — ORD-004). */
    public static void completeViaApi(long orderId) {
        AdminApi.Response r = AdminApi.post("orders/" + orderId + "/update-status/", Map.of("new_status", "completed"));
        if (!r.ok()) throw new IllegalStateException("Заказ #" + orderId + " не удалось выполнить: " + r);
    }

    /** Номер строки заказа (order_product id) первого товара — по нему форма возврата показывает строку. */
    public static long firstOrderLineId(long orderId) {
        return AdminApi.order(orderId).getAsJsonArray("products").get(0).getAsJsonObject().get("id").getAsLong();
    }

    /** Отменить заказ через API (как кнопка Canceled + «Save» с причиной «Ошибка при оформлении»). */
    public static AdminApi.Response cancelViaApi(long orderId) {
        return AdminApi.post("orders/" + orderId + "/update-status/", Map.of("new_status", "canceled", "cancel_reason", CANCEL_REASON_ID));
    }

    /** Вернуть весь товар выполненного заказа «исправным, наличными» на склад заказа (как форма Return products). */
    public static AdminApi.Response returnViaApi(long orderId) {
        JsonObject order = AdminApi.order(orderId);
        List<Map<String, Object>> items = new ArrayList<>();
        for (JsonElement p : order.getAsJsonArray("products")) {
            JsonObject line = p.getAsJsonObject();
            int quantity = line.get("quantity").getAsInt();
            int returned = intOrZero(line, "working_return_quantity") + intOrZero(line, "broken_return_quantity");
            if (quantity - returned <= 0) continue;
            items.add(Map.of("order_product", line.get("id").getAsLong(),
                    "previous_working_return_quantity", 0, "previous_broken_return_quantity", 0,
                    "working_return_quantity", quantity - returned, "broken_return_quantity", 0,
                    "payment_method", CASH_PAYMENT_ID));
        }
        long warehouse = order.getAsJsonObject("warehouse").get("id").getAsLong();
        return AdminApi.post("v2/product-returns/", Map.of("product_return_items", items, "warehouse", warehouse,
                "user", order.getAsJsonObject("user").get("id").getAsLong()));
    }

    /**
     * Откатывает тестовый заказ, в каком бы статусе он ни остался: незавершённый — отмена, выполненный — возврат.
     * Уже отменённый/возвращённый заказ не трогаем.
     */
    public static void undo(long orderId) {
        String status = AdminApi.orderStatus(orderId);
        AdminApi.Response r = switch (status) {
            case "canceled", "returned" -> null;
            case "completed" -> returnViaApi(orderId);
            default -> cancelViaApi(orderId);
        };
        if (r != null && !r.ok()) {
            throw new IllegalStateException("Заказ #" + orderId + " (" + status + ") не удалось откатить: " + r);
        }
    }

    private static int intOrZero(JsonObject o, String field) {
        return o.has(field) && !o.get(field).isJsonNull() ? o.get(field).getAsInt() : 0;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
