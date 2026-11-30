package uz.aros.autotests.tests.admin.e2e;

import com.google.gson.JsonObject;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.CreatesOrder;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.flows.TestOrders;
import uz.aros.autotests.pages.admin.OrderCardPage;
import uz.aros.autotests.pages.storefront.OrderDetailsPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.util.List;

/**
 * Сквозные сценарии «витрина ↔ админка» (лист Excel, кейсы E2E-…).
 *
 * <p>Мастер (тестовый покупатель TEST_USER_*) действует во второй вкладке на витрине ({@link #buyerPage()}), сотрудник —
 * в основной вкладке в админке. Остальные E2E-кейсы автоматизированы в своих модулях: E2E-005 — вместе с SW-004
 * ({@code SalesWindowTest}), E2E-006 — в {@code ReturnsTest}.
 */
@Epic("Admin panel")
@Feature("Сквозные сценарии")
@Tag("admin-e2e")
@CreatesOrder
public class AdminStorefrontE2ETest extends AdminUiTest {

    @Test
    @Tag("E2E-001")
    @Tag("known-defect")
    @P1
    @DisplayName("E2E-001 · Полный цикл заказа мастера: витрина → админка Completed → «Оплачено» и +1% баллов у мастера")
    void masterOrderFullCycle() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        int stockBefore = StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId());
        cleanup("корзина тестового покупателя", StorefrontApi::clearCart);
        TestOrders.Placed placed = TestOrders.placeOnStorefront(buyerPage(), variant, 1, autotestName("order"));
        cleanup("тестовый заказ #" + placed.orderId(), () -> TestOrders.undo(placed.orderId()));

        OrderDetailsPage client = new OrderDetailsPage(buyerPage()).open(placed.orderId());
        String statusBefore = client.status();
        Assertions.assertEquals(stockBefore - 1, StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId()),
                "Оформленный заказ должен списать (зарезервировать) 1 шт. из магазина");

        OrderCardPage card = new OrderCardPage(page).open(placed.orderId());
        card.chooseStatus("completed");
        Assertions.assertEquals(200, card.saveStatus(), "Админка не приняла выполнение заказа");

        client.open(placed.orderId());
        Assertions.assertNotEquals(statusBefore, client.status(), "После выполнения статус на витрине должен смениться");
        Assertions.assertEquals("Оплачено", client.paymentStatus(), "После выполнения наличного заказа клиент видит «Оплачено»");
        Assertions.assertEquals(stockBefore - 1, StorefrontApi.quantityAt(variant, TestOrders.buyerWarehouseId()),
                "Выполненный заказ окончательно списывает товар");

        // Дефект 30.11.2026 (тот же, что ORD-012): баллы за выполненный заказ мастеру не начисляются.
        String phone = TestOrders.buyer().get("username").getAsString().replaceAll("\\D", "");
        String created = AdminApi.order(placed.orderId()).get("created_datetime").getAsString();
        List<JsonObject> points = List.of();
        long deadline = System.currentTimeMillis() + 30_000;
        while (points.isEmpty() && System.currentTimeMillis() < deadline) {
            points = AdminApi.get("cashback/v2/transactions/?search=" + phone + "&page_size=5").results().stream()
                    .filter(t -> t.get("created_datetime").getAsString().compareTo(created) >= 0).toList();
            if (points.isEmpty()) page.waitForTimeout(2_000);
        }
        Assertions.assertFalse(points.isEmpty(), "Мастеру не начислен 1% баллов за выполненный заказ #" + placed.orderId());
    }

    @Test
    @Tag("E2E-002")
    @P1
    @Disabled("Заказ в долг (Hamyon): у тестового мастера кошелёк заблокирован и лимит 0; открыть лимит и выполнить заказ — "
            + "значит создать реальный долг и занять лимит филиала, общий для всех продавцов филиала")
    @DisplayName("E2E-002 · Полный цикл заказа в долг")
    void walletOrderFullCycle() {
    }

    @Test
    @Tag("E2E-003")
    @P1
    @Disabled("Проведение «Install prices» и активная акция меняют цены на витрине для ВСЕХ покупателей; без отдельного "
            + "тестового товара/витрины не выполняем (создание документа цен и акции на тестовом складе — PRICE-001, DISC-001/006)")
    @DisplayName("E2E-003 · Новая цена и акция видны на витрине")
    void newPriceAndDiscountOnStorefront() {
    }

    @Test
    @Tag("E2E-004")
    @P1
    @Disabled("Проведение прихода увеличивает реальные остатки и пересчитывает среднюю себестоимость товара; склад "
            + "QA-Warehouse-A на витрине не виден, поэтому «товар появился в наличии» проверить нельзя")
    @DisplayName("E2E-004 · Приход → наличие на витрине")
    void incomeMakesProductAvailable() {
    }
}
