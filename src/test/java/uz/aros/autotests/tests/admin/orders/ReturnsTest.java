package uz.aros.autotests.tests.admin.orders;

import com.microsoft.playwright.Locator;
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
import uz.aros.autotests.pages.admin.ReturnProductsPage;
import uz.aros.autotests.pages.storefront.OrderDetailsPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Возвраты (Orders → Return products) по заказу тестового покупателя.
 *
 * <p><b>Данные.</b> Возвращать можно только выполненный заказ, поэтому каждый тест: оформляет на витрине заказ
 * тестовым покупателем (1 шт. дешёвого товара из его магазина, наличные) → переводит его в «Completed» (через API —
 * сама смена статуса проверяется в ORD-004) → оформляет возврат через интерфейс. Возврат исправного товара наличными
 * кладёт товар обратно на склад магазина, так что итоговые остатки не меняются. Если тест упал до возврата —
 * уборка вернёт заказ через API ({@link TestOrders#undo}).
 *
 * <p>Возврат брака (RET-003) кладёт товар на склад брака реального магазина, возврат на кошелёк/баллы (RET-005/006)
 * требует кошелька и долга у клиента — эти кейсы не выполняются, причины — в {@code @Disabled}.
 */
@Epic("Admin panel")
@Feature("Заказы")
@Tag("admin-orders")
@CreatesOrder
public class ReturnsTest extends AdminUiTest {

    /** Заказ тестового покупателя на 1 шт., уже выполненный; откат зарегистрирован. */
    private TestOrders.Placed completedOrder() {
        String comment = autotestName("order");
        cleanup("корзина тестового покупателя", StorefrontApi::clearCart);
        TestOrders.Placed placed = TestOrders.placeOnStorefront(buyerPage(), TestOrders.cheapVariantInBuyerStore(1), 1, comment);
        cleanup("тестовый заказ #" + placed.orderId(), () -> TestOrders.undo(placed.orderId()));
        TestOrders.completeViaApi(placed.orderId());
        return placed;
    }

    private static String phoneDigits() {
        return TestOrders.buyer().get("username").getAsString().replaceAll("\\D", "");
    }

    /** Открывает окно возврата по первой строке заказа: клиент → строка → «Return» → склад и «Cash». */
    private Locator openFilledReturnDialog(ReturnProductsPage returns, long orderId) {
        returns.openCreate().chooseCustomer(phoneDigits(), TestOrders.buyerId());
        Locator dialog = returns.openReturnDialog(TestOrders.firstOrderLineId(orderId));
        returns.fillDialog(dialog, TestOrders.buyerWarehouseName(), "Cash");
        return dialog;
    }

    @Test
    @Tag("RET-002")
    @P1
    @DisplayName("RET-002 · Возврат исправного товара наличными: возврат создан, заказ «Returned», товар снова на складе")
    void workingReturnForCash() {
        TestOrders.Placed placed = completedOrder();
        int stockAfterSale = StorefrontApi.quantityAt(placed.variantId(), placed.warehouseId());
        ReturnProductsPage returns = new ReturnProductsPage(page);
        Locator dialog = openFilledReturnDialog(returns, placed.orderId());

        returns.typeQuantity(returns.workingReturn(dialog), 1);
        assertThat(dialog).containsText("Return quantity: 1 pcs");
        long returnId = returns.submit(dialog);

        Assertions.assertEquals("returned", AdminApi.orderStatus(placed.orderId()), "После полного возврата заказ — «Returned»");
        Assertions.assertEquals(stockAfterSale + 1, StorefrontApi.quantityAt(placed.variantId(), placed.warehouseId()),
                "Исправный товар должен вернуться в рабочий остаток магазина");
        returns.openView(returnId);
        assertTextsPresent(returns, "#" + placed.orderId(), "Total returning: 1 pcs", "(ID: " + placed.variantId() + ")");
    }

    @Test
    @Tag("RET-003")
    @P2
    @Disabled("Возврат брака кладёт товар на склад брака реального магазина (остаток брака меняется на общем staging); "
            + "тестового склада брака у магазина тестового покупателя нет")
    @DisplayName("RET-003 · Брак и исправный в одной строке")
    void brokenAndWorkingInOneLine() {
    }

    @Test
    @Tag("RET-004")
    @P1
    @DisplayName("RET-004 · Вернуть больше проданного нельзя; полностью возвращённая строка больше не предлагается")
    void cannotReturnMoreThanSold() {
        TestOrders.Placed placed = completedOrder();
        ReturnProductsPage returns = new ReturnProductsPage(page);
        Locator dialog = openFilledReturnDialog(returns, placed.orderId());

        returns.typeQuantity(returns.workingReturn(dialog), 2);
        assertThat(returns.workingReturn(dialog)).hasValue("1");
        assertThat(dialog).containsText("Return quantity: 1 pcs");
        returns.submit(dialog);

        returns.openCreate().chooseCustomer(phoneDigits(), TestOrders.buyerId());
        returns.table().rows().first().waitFor();
        assertThat(returns.orderLine(TestOrders.firstOrderLineId(placed.orderId()))).hasCount(0);
    }

    @Test
    @Tag("RET-005")
    @P2
    @Disabled("Нужен заказ, оплаченный Hamyon или баллами: у тестового мастера кошелёк заблокирован и 0 баллов")
    @DisplayName("RET-005 · Возврат на кошелёк и баллы")
    void returnToWalletAndPoints() {
    }

    @Test
    @Tag("RET-006")
    @P2
    @Disabled("Нужен клиент с просроченным долгом: у тестового мастера долга нет, а создать просрочку можно только "
            + "реальным долгом филиала с ожиданием срока")
    @DisplayName("RET-006 · Возврат при просроченном долге — только на кошелёк")
    void overdueDebtReturnsOnlyToWallet() {
    }

    @Test
    @Tag("RET-007")
    @P3
    @DisplayName("RET-007 · Чек возврата (наличные / итого) и этикетка товара")
    void returnCheckAndLabel() {
        TestOrders.Placed placed = completedOrder();
        ReturnProductsPage returns = new ReturnProductsPage(page);
        Locator dialog = openFilledReturnDialog(returns, placed.orderId());
        returns.typeQuantity(returns.workingReturn(dialog), 1);
        long returnId = returns.submit(dialog);

        returns.openView(returnId);
        Locator check = returns.openPrint("Print Check");
        assertThat(check).containsText("ID: #" + returnId);
        assertThat(check).containsText(TestOrders.buyer().get("username").getAsString());
        assertThat(check).containsText("(ID: " + placed.variantId() + ")");
        assertThat(check).containsText("Naqd");          // строка возврата наличными (чек печатается на узбекском)
        assertThat(check).containsText("Jami qaytarish"); // «итого к возврату»
        page.keyboard().press("Escape");
        check.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));

        Locator label = returns.openPrint("Print label");
        assertThat(label).containsText("ID: " + placed.variantId());
    }

    @Test
    @Tag("E2E-006")
    @Tag("known-defect")
    @P2
    @DisplayName("E2E-006 · Мастер видит возврат по своему заказу на витрине: статус «Возвращён», оплата «Возвращено»")
    void clientSeesReturnedOrder() {
        TestOrders.Placed placed = completedOrder();
        ReturnProductsPage returns = new ReturnProductsPage(page);
        Locator dialog = openFilledReturnDialog(returns, placed.orderId());
        returns.typeQuantity(returns.workingReturn(dialog), 1);
        returns.submit(dialog);

        OrderDetailsPage client = new OrderDetailsPage(buyerPage()).open(placed.orderId());
        Assertions.assertEquals("Возвращено", client.paymentStatus(), "Статус оплаты возвращённого заказа на витрине");
        // Дефект 30.11.2026: полностью возвращённый заказ витрина показывает со статусом «Отменен»
        // (в админке он «Returned»), хотя по кейсу RET-002 клиент должен видеть «Возвращён».
        Assertions.assertTrue(client.status().startsWith("Возвращ"),
                "Клиент должен видеть статус «Возвращён», а видит «" + client.status() + "»");
    }
}
