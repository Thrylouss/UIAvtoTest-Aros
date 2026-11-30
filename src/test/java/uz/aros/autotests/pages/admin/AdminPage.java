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
        page.navigate(EnvConfig.adminBaseUrl() + path);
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
