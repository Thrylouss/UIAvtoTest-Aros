package uz.aros.autotests.pages.admin.components;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;

import java.util.List;

/**
 * Таблица списка в админке (заказы, пользователи, приходы…) вместе с её пагинацией.
 *
 * <p>Все списки админки собраны из одного компонента, поэтому и Page Object один:
 * <ul>
 *   <li>сама таблица — обычный {@code <table>} внутри {@code <main>};</li>
 *   <li>пагинация — блок {@code <nav>} под таблицей: кнопки с номерами страниц («1», «2», …, последняя);</li>
 *   <li>размер страницы — выпадающий список (role=combobox) с текущим значением «10».</li>
 * </ul>
 */
public class AdminTable extends BasePage {

    private final Locator table;

    public AdminTable(Page page) {
        super(page);
        this.table = page.locator("main table").first();
    }

    /** Дождаться, пока сервер вернул данные и в таблице появилась хотя бы одна строка. */
    @Step("Дождаться строк таблицы")
    public AdminTable waitForRows() {
        rows().first().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        // Пока данные грузятся, таблица показывает пустые строки-«скелеты» — ждём строку с настоящим текстом.
        page.waitForCondition(() -> !firstRowText().isEmpty(), new Page.WaitForConditionOptions().setTimeout(20_000));
        return this;
    }

    public Locator rows() {
        return table.locator("tbody tr");
    }

    public int rowCount() {
        return rows().count();
    }

    /** Заголовки колонок (пустые заголовки — колонки с галочками и кнопками — пропускаются). */
    public List<String> headers() {
        table.locator("thead th").first().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return table.locator("thead th").allInnerTexts().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim()).filter(s -> !s.isEmpty()).toList();
    }

    /** Текст ячейки: строка и колонка считаются с нуля. */
    public String cell(int row, int column) {
        return rows().nth(row).locator("td").nth(column).innerText().replaceAll("\\s+", " ").trim();
    }

    /** Текст первой строки целиком — удобно сравнивать «до» и «после» смены страницы или фильтра. */
    public String firstRowText() {
        return rows().first().innerText().replaceAll("\\s+", " ").trim();
    }

    /** Значения одной колонки по всем видимым строкам. */
    public List<String> column(int column) {
        return rows().locator("td:nth-child(" + (column + 1) + ")").allInnerTexts().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim()).toList();
    }

    // ------------------------------------------------------------------ пагинация

    private Locator pagination() {
        return page.locator("main nav").last();
    }

    @Step("Перейти на страницу {number} списка")
    public AdminTable goToPage(int number) {
        String before = firstRowText();
        pagination().getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(String.valueOf(number)).setExact(true)).click();
        waitUntilFirstRowDiffersFrom(before);
        return this;
    }

    /** Выпадающий список «строк на странице». */
    public Locator pageSizeSelect() {
        return page.locator("main [role=combobox]").last();
    }

    @Step("Выбрать размер страницы {size}")
    public AdminTable setPageSize(int size) {
        pageSizeSelect().click();
        page.getByRole(com.microsoft.playwright.options.AriaRole.OPTION,
                new Page.GetByRoleOptions().setName(String.valueOf(size)).setExact(true)).click();
        // Ждём, пока строк станет больше прежних 10 (сервер отдаёт новую страницу не мгновенно).
        page.waitForCondition(() -> rowCount() > 10, new Page.WaitForConditionOptions().setTimeout(20_000));
        return this;
    }

    /** Ждёт, пока первая строка таблицы сменится (признак того, что пришла другая страница данных). */
    public void waitUntilFirstRowDiffersFrom(String before) {
        page.waitForCondition(() -> rowCount() > 0 && !firstRowText().equals(before),
                new Page.WaitForConditionOptions().setTimeout(20_000));
    }
}
