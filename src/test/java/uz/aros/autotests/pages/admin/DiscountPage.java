package uz.aros.autotests.pages.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * Акция (Products actions → Discount): {@code /products-actions/discount/create} и карточка акции.
 *
 * <p>Поля формы: период (календарь на два месяца; прошедшие дни недоступны; без дат акция сохраняется черновиком),
 * склады (всплывающий список с галочками, по умолчанию «All warehouses»), названия UZ/RU/EN и строки товаров:
 * для каждого товара показаны текущие цены B2C/B2M/B2B и поля скидочных цен, рядом — рассчитанный процент скидки.
 */
public class DiscountPage extends AdminPage {

    public DiscountPage(Page page) {
        super(page);
    }

    @Step("Открыть новую акцию")
    public DiscountPage openCreate() {
        open("/products-actions/discount/create");
        return this;
    }

    @Step("Открыть акцию #{id}")
    public DiscountPage openDiscount(long id) {
        open("/products-actions/discount/" + id);
        main().locator("tbody tr").first().waitFor();
        return this;
    }

    /** Кнопка периода — первая кнопка формы (её подпись: «---- -- -- ---- -- --» или выбранные даты). */
    public Locator periodButton() {
        return main().getByRole(AriaRole.BUTTON).first();
    }

    /** День в открытом календаре. */
    public Locator day(LocalDate date) {
        String month = date.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + date.getYear();
        return page.getByRole(AriaRole.GRID, new Page.GetByRoleOptions().setName(month))
                .getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(String.valueOf(date.getDayOfMonth())).setExact(true)).first();
    }

    @Step("Период акции {from} — {to}")
    public DiscountPage choosePeriod(LocalDate from, LocalDate to) {
        periodButton().click();
        day(from).click();
        day(to).click();
        page.keyboard().press("Escape");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(periodButton()).containsText(from.toString());
        return this;
    }

    @Step("Склад акции «{warehouse}»")
    public DiscountPage chooseOnlyWarehouse(String warehouse) {
        main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select warehouse")).click();
        dialog().getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText(warehouse)).first().click();
        page.keyboard().press("Escape");
        return this;
    }

    public DiscountPage fillTitles(String title) {
        main().getByPlaceholder("Title uz").fill(title);
        main().getByPlaceholder("Title ru").fill(title);
        main().getByPlaceholder("Title en").fill(title);
        return this;
    }

    @Step("Добавить товар {variantId}")
    public DiscountPage addProduct(long variantId) {
        button("Add").click();
        reactSelect(main().locator("tbody tr").last(), "Select product", String.valueOf(variantId), "ID: " + variantId);
        // Текущие цены подтягиваются с сервера после выбора товара.
        page.waitForCondition(() -> currentPrice(lastRow(), 0) > 0, new Page.WaitForConditionOptions().setTimeout(20_000));
        return this;
    }

    public Locator lastRow() {
        return main().locator("tbody tr").last();
    }

    /** Поля скидочных цен строки: 0 — B2C, 1 — B2M, 2 — B2B. */
    public Locator discountInput(Locator row, int priceType) {
        return row.locator("input:not([role])").nth(priceType);
    }

    /** Текущая цена строки по типу (0 — B2C, 1 — B2M, 2 — B2B): колонки 5, 8, 11. */
    public long currentPrice(Locator row, int priceType) {
        String text = row.locator("td").nth(5 + priceType * 3).innerText().replaceAll("\\D", "");
        return text.isEmpty() ? 0 : Long.parseLong(text);
    }

    /** Рассчитанный процент скидки по типу цены («- 10.0%»). */
    public String percent(Locator row, int priceType) {
        return row.locator("td").nth(7 + priceType * 3).innerText().replaceAll("\\s+", " ").trim();
    }

    /** Ставит скидочную цену по каждому типу цены как {@code factor} × текущая цена этого типа (у типов цены разные). */
    public DiscountPage setDiscountFactor(Locator row, double factor) {
        for (int t = 0; t < 3; t++) {
            discountInput(row, t).fill(String.valueOf(Math.round(currentPrice(row, t) * factor)));
        }
        return this;
    }

    /** Ставит скидочную цену = текущая цена типа + {@code delta}. */
    public DiscountPage setDiscountDelta(Locator row, long delta) {
        for (int t = 0; t < 3; t++) {
            discountInput(row, t).fill(String.valueOf(currentPrice(row, t) + delta));
        }
        return this;
    }
}
