package uz.aros.autotests.pages.admin;

import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;

/**
 * Возврат товара (Orders → Return products): {@code /orders/return-products/create} и {@code …/view/{id}}.
 *
 * <p>Как оформляется возврат в интерфейсе:
 * <ol>
 *   <li>«Select Customer» — поиск клиента по телефону; таблица ниже показывает строки его выполненных заказов, которые
 *       ещё можно вернуть (полностью возвращённые строки сюда не попадают);</li>
 *   <li>отметить строку галочкой и нажать «Return» — откроется окно «Product return»;</li>
 *   <li>в окне выбрать склад возврата, способ возврата денег («Payment method») и количество «Working return»
 *       (исправный) / «Broken return» (брак); поле не даёт ввести больше, чем можно вернуть;</li>
 *   <li>«Return» в окне — {@code POST /v2/product-returns/}.</li>
 * </ol>
 */
public class ReturnProductsPage extends AdminPage {

    public ReturnProductsPage(Page page) {
        super(page);
    }

    @Step("Открыть форму возврата")
    public ReturnProductsPage openCreate() {
        open("/orders/return-products/create");
        return this;
    }

    @Step("Выбрать клиента {phoneDigits}")
    public ReturnProductsPage chooseCustomer(String phoneDigits, long userId) {
        reactSelect(main(), "Select Customer", phoneDigits, "ID: " + userId);
        return this;
    }

    /** Строка таблицы по номеру строки заказа (колонка «Id»). */
    public Locator orderLine(long orderProductId) {
        return main().locator("tbody tr").filter(new Locator.FilterOptions().setHas(
                page.locator("td", new Page.LocatorOptions().setHasText(java.util.regex.Pattern.compile("^" + orderProductId + "$")))));
    }

    @Step("Отметить строку заказа {orderProductId} и открыть окно возврата")
    public Locator openReturnDialog(long orderProductId) {
        Locator line = orderLine(orderProductId);
        line.first().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        line.first().getByRole(AriaRole.CHECKBOX).click();
        button("Return").click();
        Locator dialog = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Product return"));
        dialog.waitFor();
        return dialog;
    }

    @Step("Склад возврата «{warehouse}», способ возврата «{payment}»")
    public void fillDialog(Locator dialog, String warehouse, String payment) {
        reactSelect(dialog, "Select warehouse", warehouse, warehouse);
        radixSelect(dialog.locator("tbody"), "Payment method", payment);
    }

    /** Поле «Working return» (исправный) первой строки окна. */
    public Locator workingReturn(Locator dialog) {
        return dialog.locator("tbody tr").first().locator("input[inputmode=decimal]").nth(0);
    }

    public Locator brokenReturn(Locator dialog) {
        return dialog.locator("tbody tr").first().locator("input[inputmode=decimal]").nth(1);
    }

    /** Ввод количества: поле принимает только набор с клавиатуры (обычный fill React-форма игнорирует). */
    public void typeQuantity(Locator input, int quantity) {
        input.click();
        input.press("ControlOrMeta+A");
        input.press("Backspace");
        input.pressSequentially(String.valueOf(quantity));
    }

    /** «Return» в окне: ждёт ответ сервера, возвращает id созданного возврата. */
    @Step("Оформить возврат")
    public long submit(Locator dialog) {
        com.microsoft.playwright.Response r = submitAndGetResponse("POST", "/product-returns/",
                () -> dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Return").setExact(true)).click());
        if (r.status() != 201) {
            throw new AssertionError("Возврат не оформлен: " + r.status() + " " + r.text());
        }
        return JsonParser.parseString(r.text()).getAsJsonObject().get("id").getAsLong();
    }

    @Step("Открыть возврат #{id}")
    public ReturnProductsPage openView(long id) {
        open("/orders/return-products/view/" + id);
        main().getByText("Return information").waitFor();
        return this;
    }

    /** Окно печати («Print Check» / «Print label»): нажимает кнопку и возвращает открывшийся диалог. */
    public Locator openPrint(String buttonName) {
        button(buttonName).click();
        Locator dialog = page.getByRole(AriaRole.DIALOG).last();
        dialog.waitFor();
        return dialog;
    }
}
