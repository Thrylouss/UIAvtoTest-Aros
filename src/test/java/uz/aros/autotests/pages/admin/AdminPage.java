package uz.aros.autotests.pages.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.admin.components.AdminShell;
import uz.aros.autotests.pages.admin.components.AdminTable;

import java.util.List;

/**
 * Универсальный Page Object любой внутренней страницы админки.
 *
 * <p>Страницы админки собраны из одних и тех же «кирпичей» (таблица, фильтры, кнопки, диалоги, формы с
 * подсветкой ошибок), поэтому одного класса хватает на все 57 страниц — какая именно страница открыта,
 * задаёт {@link AdminPages} или путь. Содержимое всегда ищется внутри {@code <main>}: так в локаторы не
 * попадают боковое меню и шапка (там тоже есть «Orders», «Create»…).
 */
public class AdminPage extends BasePage {

    public AdminPage(Page page) {
        super(page);
    }

    @Step("Открыть страницу админки {target}")
    public AdminPage open(AdminPages target) {
        return open(target.path);
    }

    @Step("Открыть страницу админки {path}")
    public AdminPage open(String path) {
        // Ждём только DOMContentLoaded (и до 30 с): событие «load» ждёт ещё и картинки/шрифты, а на медленной сети это
        // единственное, что не успевает за 10 с. Готовность самой страницы проверяем ниже — по появлению <main>.
        page.navigate(EnvConfig.adminBaseUrl() + path, new Page.NavigateOptions()
                .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.DOMCONTENTLOADED).setTimeout(30_000));
        main().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return this;
    }

    /** Область содержимого страницы (без меню и шапки). */
    public Locator main() {
        return page.locator("main").first();
    }

    public AdminTable table() {
        return new AdminTable(page);
    }

    public AdminShell shell() {
        return new AdminShell(page);
    }

    /** Кнопка в содержимом страницы по точной подписи («Create», «Save», «Filter»…). */
    public Locator button(String name) {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true)).first();
    }

    /** Ссылка в содержимом страницы по точной подписи (часто «Create» — это именно ссылка, а не кнопка). */
    public Locator link(String name) {
        return main().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(name).setExact(true)).first();
    }

    /** Вкладка (role=tab) по началу подписи: у вкладок бывает счётчик — «Subcategories (11)». */
    public Locator tab(String nameStartsWith) {
        return main().getByRole(AriaRole.TAB).filter(new Locator.FilterOptions().setHasText(nameStartsWith)).first();
    }

    /** Открытое модальное окно (диалог создания/подтверждения). */
    public Locator dialog() {
        return page.getByRole(AriaRole.DIALOG).first();
    }

    /** Видимый текст содержимого страницы одной строкой — для проверок «на странице есть подпись X». */
    public String text() {
        return main().innerText().replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------ выпадающие списки

    /**
     * Выпадающий список с поиском (библиотека react-select): «Select user», «Select sale type», «Brand»…
     *
     * <p>Как его узнать: в дереве доступности это {@code combobox} внутри блока с CSS-классом {@code …-control}, а над
     * ним лежит текст-заглушка (placeholder) или уже выбранное значение. Сам {@code <input>} крошечный и перекрыт
     * заглушкой — Playwright честно ждёт, пока по нему можно будет кликнуть, и падает по таймауту. Поэтому кликаем
     * по всему блоку-контролу, а не по input.
     *
     * @param scope         где искать (страница, диалог, строка таблицы)
     * @param shownText     заглушка или текущее значение поля («Select sale type», «Customer's choice»)
     * @param search        что напечатать для поиска (пусто — не печатать, просто открыть список)
     * @param optionText    начало подписи нужного варианта
     */
    @Step("Выбрать «{optionText}» в списке «{shownText}»")
    public void reactSelect(Locator scope, String shownText, String search, String optionText) {
        scope.locator("[class*='-control']").filter(new Locator.FilterOptions().setHasText(shownText)).first().click();
        typeAndPick(search, optionText);
    }

    /** react-select, у поля ввода которого есть доступное имя ({@code aria-label}) — самый точный способ найти поле. */
    @Step("Выбрать «{optionText}» в поле «{ariaLabel}»")
    public void reactSelectByAriaLabel(Locator scope, String ariaLabel, String search, String optionText) {
        scope.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName(ariaLabel).setExact(true))
                .locator("xpath=ancestor::*[contains(@class,'-control')][1]").click();
        typeAndPick(search, optionText);
    }

    /** Печатает запрос в открытый react-select и выбирает вариант; при пустой выдаче печатает запрос ещё раз. */
    private void typeAndPick(String search, String optionText) {
        if (search != null && !search.isEmpty()) {
            page.keyboard().type(search);
        }
        Locator option = page.getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText(optionText)).first();
        try {
            option.waitFor(new Locator.WaitForOptions().setTimeout(10_000));
        } catch (com.microsoft.playwright.TimeoutError notYet) {
            // Поиск с сервера срабатывает с задержкой и иногда отвечает на ещё не допечатанный текст — выдача остаётся
            // пустой. Стираем и печатаем запрос заново: второй раз сервер отвечает уже на полный текст.
            if (search == null || search.isEmpty()) throw notYet;
            page.keyboard().press("ControlOrMeta+A");
            page.keyboard().press("Backspace");
            page.waitForTimeout(500);
            page.keyboard().type(search, new com.microsoft.playwright.Keyboard.TypeOptions().setDelay(80));
            option.waitFor(new Locator.WaitForOptions().setTimeout(15_000));
        }
        option.click();
    }

    /**
     * Тот же react-select, но найденный по подписи НАД полем — для полей без заглушки (например, «Provider» в приходе).
     */
    @Step("Выбрать «{optionText}» в поле «{label}»")
    public void reactSelectByLabel(Locator scope, String label, String search, String optionText) {
        scope.getByText(label, new Locator.GetByTextOptions().setExact(true)).first()
                .locator("xpath=following::*[contains(@class,'-control')][1]").click();
        typeAndPick(search, optionText);
    }


    /**
     * Обычный выпадающий список (Radix Select): кнопка {@code role=combobox} с текущим значением, варианты — {@code role=option}.
     * Варианты выбираются клавиатурой: внутри модальных окон клик мышью по варианту Radix иногда «не долетает»
     * (окно-подложка перехватывает событие), а стрелки + Enter работают всегда.
     */
    @Step("Выбрать «{optionText}» в списке «{shownText}»")
    public void radixSelect(Locator scope, String shownText, String optionText) {
        scope.getByRole(AriaRole.COMBOBOX).filter(new Locator.FilterOptions().setHasText(shownText)).first().click();
        Locator options = page.getByRole(AriaRole.OPTION);
        options.first().waitFor();
        // Варианты могут подгружаться с сервера уже ПОСЛЕ открытия списка (например, причины отмены заказа):
        // ждём до 10 секунд, пока нужный вариант появится.
        long deadline = System.currentTimeMillis() + 10_000;
        java.util.List<String> labels = options.allInnerTexts().stream().map(String::trim).toList();
        while (labels.stream().noneMatch(l -> l.startsWith(optionText)) && System.currentTimeMillis() < deadline) {
            page.waitForTimeout(300);
            labels = options.allInnerTexts().stream().map(String::trim).toList();
        }
        int index = -1;
        for (int i = 0; i < labels.size(); i++) {
            if (labels.get(i).startsWith(optionText)) { index = i; break; }
        }
        if (index < 0) {
            page.keyboard().press("Escape");
            throw new AssertionError("В списке «" + shownText + "» нет варианта «" + optionText + "». Есть: " + labels);
        }
        // Radix при открытии подсвечивает выбранный (или первый) вариант — встаём на самый верх и идём вниз.
        page.keyboard().press("Home");
        for (int i = 0; i < index; i++) {
            page.keyboard().press("ArrowDown");
        }
        page.keyboard().press("Enter");
    }

    // ------------------------------------------------------------------ ответы сервера и уведомления

    /**
     * Выполняет действие и ждёт ответ сервера на изменяющий запрос, адрес которого содержит {@code urlPart}.
     * Возвращает код ответа — тест сам решает, какой код считать правильным (201 при создании, 400 при ошибке…).
     */
    public int submitAndWait(String method, String urlPart, Runnable action) {
        com.microsoft.playwright.Response response = page.waitForResponse(
                r -> r.request().method().equals(method) && r.url().contains(urlPart),
                new Page.WaitForResponseOptions().setTimeout(30_000), action);
        return response.status();
    }

    /** То же, но возвращает тело ответа (JSON строкой) — например, чтобы узнать id созданной записи. */
    public com.microsoft.playwright.Response submitAndGetResponse(String method, String urlPart, Runnable action) {
        return page.waitForResponse(r -> r.request().method().equals(method) && r.url().contains(urlPart),
                new Page.WaitForResponseOptions().setTimeout(30_000), action);
    }

    /** Всплывающее уведомление (toast) — у админки это блок {@code [data-sonner-toast]} или {@code li[role=status]}. */
    public Locator toast() {
        return page.locator("[data-sonner-toast], li[role=status], [role=status][data-state=open]").last();
    }

    /** Загрузить файл в поле «Click to upload or drop a file here». */
    @Step("Загрузить картинку {file}")
    public void uploadImage(java.nio.file.Path file) {
        main().locator("input[type=file]").first().setInputFiles(file);
    }

    /**
     * Подписи полей, которые форма подсветила как ошибочные.
     *
     * <p>Формы админки при неудачной проверке красят подпись поля (CSS-класс {@code text-destructive}) и
     * иногда добавляют под полем текст ошибки с тем же классом. Запрос на сервер при этом не отправляется.
     */
    public List<String> invalidFieldTexts() {
        Locator invalid = main().locator(".text-destructive");
        try {
            invalid.first().waitFor(new Locator.WaitForOptions().setTimeout(5_000));
        } catch (com.microsoft.playwright.TimeoutError none) {
            return List.of();
        }
        return invalid.allInnerTexts().stream().map(s -> s.replaceAll("\\s+", " ").trim()).filter(s -> !s.isEmpty()).distinct().toList();
    }
}
