package uz.aros.autotests.pages.admin;

import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;

/**
 * Документ «Окна продаж» (Orders → Sales window): {@code /orders/sales-window-list/create} и {@code …/{id}}.
 *
 * <p>Это «предложение товара клиенту»: сотрудник выбирает клиента, склад подставляется сам (склад клиента), тип продажи
 * («Handed over» — передан, ждёт без таймера; «Offered» — предложение с таймером автовозврата), способ оплаты или
 * «Customer's choice», и строки товаров. «Save» резервирует товар на складе, «Send» показывает документ клиенту
 * на витрине (Профиль → Спецзаказ), «Cancel» отменяет документ и снимает резерв.
 *
 * <p>Все выпадающие списки здесь — react-select с поиском (см. {@link AdminPage#reactSelect}).
 */
public class SalesWindowPage extends AdminPage {

    public SalesWindowPage(Page page) {
        super(page);
    }

    @Step("Открыть новый документ окна продаж")
    public SalesWindowPage openCreate() {
        open("/orders/sales-window-list/create");
        return this;
    }

    @Step("Открыть документ окна продаж #{id}")
    public SalesWindowPage openDocument(long id) {
        open("/orders/sales-window-list/" + id);
        main().getByText("Total").first().waitFor();
        return this;
    }

    @Step("Выбрать клиента по телефону {phoneDigits}")
    public SalesWindowPage chooseCustomer(String phoneDigits, long userId) {
        reactSelect(main(), "Select user", phoneDigits, "ID: " + userId);
        return this;
    }

    /** Тип продажи: «Handed over» или «Offered». {@code shown} — что сейчас написано в поле (заглушка или значение). */
    @Step("Тип продажи: «{type}»")
    public SalesWindowPage chooseSaleType(String shown, String type) {
        reactSelect(main(), shown, "", type);
        return this;
    }

    public Locator lastRow() {
        return main().locator("tbody tr").last();
    }

    /** Нажимает «Add», ищет товар по ID варианта и ставит количество. */
    @Step("Добавить товар {variantId} × {quantity}")
    public SalesWindowPage addProduct(long variantId, int quantity) {
        button("Add").click();
        reactSelect(lastRow(), "Select product", String.valueOf(variantId), "ID: " + variantId);
        // После выбора товара строка перерисовывается, пока с сервера едут остатки («In warehouse»): клик по «+» в этот
        // момент теряется. Поэтому ждём остатки и жмём «+», пока число в поле не дойдёт до нужного (через поле
        // вписать нельзя: React иногда возвращает прежний 0).
        Locator row = lastRow();
        page.waitForCondition(() -> row.locator("td").nth(2).innerText().matches(".*\\d.*"),
                new Page.WaitForConditionOptions().setTimeout(20_000));
        Locator plus = row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("+").setExact(true));
        long deadline = System.currentTimeMillis() + 15_000;
        while (currentQuantity(row) < quantity && System.currentTimeMillis() < deadline) {
            plus.click();
            page.waitForTimeout(300);
        }
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(quantityInput(row)).hasValue(String.valueOf(quantity));
        return this;
    }

    private int currentQuantity(Locator row) {
        String v = quantityInput(row).inputValue().replaceAll("\\D", "");
        return v.isEmpty() ? 0 : Integer.parseInt(v);
    }

    public Locator quantityInput(Locator row) {
        return row.locator("input[type=number]");
    }

    /** Колонка «In warehouse» строки — остаток на складе с учётом резервов. */
    public int inWarehouse(Locator row) {
        return Integer.parseInt(row.locator("td").nth(2).innerText().replaceAll("\\D", ""));
    }

    /** Колонка «Available quantity» строки — сколько можно заказать. */
    public int available(Locator row) {
        return Integer.parseInt(row.locator("td").nth(3).innerText().replaceAll("\\D", ""));
    }

    /** «Save» нового документа: ждёт ответ сервера и возвращает номер созданного документа. */
    @Step("Сохранить новый документ")
    public long saveNew() {
        com.microsoft.playwright.Response r = submitAndGetResponse("POST", "/sales-window/", () -> button("Save").click());
        if (r.status() != 201) {
            throw new AssertionError("Документ окна продаж не создан: " + r.status() + " " + r.text());
        }
        long id = JsonParser.parseString(r.text()).getAsJsonObject().get("id").getAsLong();
        page.waitForURL(url -> url.endsWith("/sales-window-list/" + id));
        return id;
    }

    /** «Save» / «Send» / «Cancel» существующего документа — все шлют PATCH документа; возвращает код ответа. */
    @Step("Нажать «{name}» в документе")
    public int pressAndWait(String name) {
        return submitAndWait("PATCH", "/sales-window/", () -> button(name).click());
    }

    /** Подпись статуса рядом с «Total» (у сохранённого документа — «Saved»). */
    public String statusLabel() {
        return main().getByText("Total", new Locator.GetByTextOptions().setExact(true)).locator("xpath=..").innerText()
                .replaceAll("\\s+", " ").trim();
    }

    /** Строка документа в списке Sales window (список открывается заново). */
    @Step("Найти документ #{id} в списке окна продаж")
    public Locator listRow(long id) {
        open(AdminPages.SALES_WINDOW);
        table().waitForRows();
        Locator row = main().locator("tbody tr").filter(new Locator.FilterOptions()
                .setHas(page.locator("td:first-child", new Page.LocatorOptions().setHasText(java.util.regex.Pattern.compile("^" + id + "$")))));
        row.first().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return row.first();
    }

    /** Текст ячейки строки списка по названию колонки («Status», «Type», «Timer»…). */
    public String listCell(Locator row, String column) {
        // Номер ячейки считаем по ПОЛНОМУ списку заголовков (с пустыми служебными колонками), чтобы он совпал с номером <td>.
        java.util.List<String> all = main().locator("thead th").allInnerTexts().stream().map(s -> s.replaceAll("\\s+", " ").trim()).toList();
        int index = all.indexOf(column);
        if (index < 0) throw new AssertionError("В списке окна продаж нет колонки «" + column + "»: " + all);
        return row.locator("td").nth(index).innerText().replaceAll("\\s+", " ").trim();
    }

    public Locator saleTypeControl() {
        return main().locator("[class*='-control']").nth(2);
    }

    public Locator printButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Print").setExact(true));
    }
}
