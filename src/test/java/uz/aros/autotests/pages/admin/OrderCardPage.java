package uz.aros.autotests.pages.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;

import java.util.List;

/**
 * Карточка заказа в админке — {@code /orders/{id}}.
 *
 * <p>Как устроен блок «Order status». Три группы переключателей (radio): «Payment» (оплата), «Order» (статус
 * заказа) и «Delivery» (доставка). Значение радиокнопки ({@code value}) — системное имя статуса:
 * {@code created}, {@code send} (подпись «Sent»), {@code received}, {@code completed}, {@code canceled}, {@code returned}.
 * Недоступные переходы сайт выключает ({@code disabled}). Изменение применяется только кнопкой «Save» — она шлёт
 * {@code POST /orders/{id}/update-status/}.
 *
 * <p>Группы ищем по заголовку над ними: значение {@code canceled} есть и у оплаты, и у заказа, поэтому искать
 * радиокнопку по одному значению по всей странице нельзя.
 */
public class OrderCardPage extends AdminPage {

    public OrderCardPage(Page page) {
        super(page);
    }

    @Step("Открыть карточку заказа #{orderId}")
    public OrderCardPage open(long orderId) {
        open("/orders/" + orderId);
        statusGroup("Order").locator("[role=radio]").first().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return this;
    }

    /** Группа переключателей под заголовком «Payment» / «Order» / «Delivery». */
    public Locator statusGroup(String heading) {
        return main().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName(heading).setExact(true).setLevel(3))
                .locator("xpath=following-sibling::*[@role='radiogroup'][1]");
    }

    public Locator orderStatus(String value) {
        return statusGroup("Order").locator("[role=radio][value='" + value + "']");
    }

    /** Значение отмеченной радиокнопки в группе («created», «completed»…). */
    public String checked(String heading) {
        Locator on = statusGroup(heading).locator("[role=radio][data-state=checked]");
        return on.count() == 0 ? "" : on.first().getAttribute("value");
    }

    /** Значения переходов, которые сейчас доступны в группе «Order». */
    public List<String> enabledOrderStatuses() {
        return statusGroup("Order").locator("[role=radio]:not([disabled])").all().stream()
                .map(r -> r.getAttribute("value")).toList();
    }

    @Step("Выбрать статус заказа «{value}»")
    public OrderCardPage chooseStatus(String value) {
        orderStatus(value).click();
        return this;
    }

    /** Кнопка «Save» блока статусов (в карточке есть и другие кнопки — ищем ту, что сразу после групп статусов). */
    public Locator saveButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).first();
    }

    /** Нажимает «Save» и ждёт ответ сервера на смену статуса; возвращает код ответа. */
    @Step("Сохранить статус заказа")
    public int saveStatus() {
        return submitAndWait("POST", "/update-status/", () -> saveButton().click());
    }

    // ------------------------------------------------------------------ отмена

    public Locator cancelReasonSelect() {
        return main().getByText("Cancellation reason", new Locator.GetByTextOptions().setExact(true))
                .locator("xpath=..").getByRole(AriaRole.COMBOBOX);
    }

    @Step("Выбрать причину отмены «{reason}»")
    public OrderCardPage chooseCancelReason(String reason) {
        radixSelect(main().getByText("Cancellation reason", new Locator.GetByTextOptions().setExact(true)).locator("xpath=.."),
                "", reason);
        return this;
    }

    /** Поле комментария к отмене (появляется для причины «Other»). */
    public Locator cancelComment() {
        return main().getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Write a comment"));
    }

    /** Текст ошибки под полем причины («A reason must be selected», «A comment is required»). */
    public Locator cancelError() {
        return main().getByText("Cancellation reason", new Locator.GetByTextOptions().setExact(true))
                .locator("xpath=../..").locator("p.text-destructive").first();
    }

    // ------------------------------------------------------------------ оплата, печать, блоки

    /** Текст блока «Payment» справа (способ оплаты, суммы, срок). */
    public String paymentBlock() {
        return main().getByText("Payment method:", new Locator.GetByTextOptions().setExact(true))
                .locator("xpath=ancestor::div[.//h2][1]").innerText().replaceAll("\\s+", " ").trim();
    }

    public Locator changePaymentButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Change payment method"));
    }

    public Locator printButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Print").setExact(true));
    }

    /** Окно «Print Check» с печатной формой чека. */
    @Step("Нажать «Print»")
    public Locator openPrintCheck() {
        printButton().click();
        Locator dialog = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Print Check"));
        dialog.waitFor();
        return dialog;
    }
}
