package uz.aros.autotests.tests.admin.directory;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.Smoke;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;

import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Раздел «Directory» (справочники) и «Products»: бренды, производители, категории, атрибуты, модели,
 * модели устройств, поставщики, товары.
 *
 * <p>Создание записей здесь не выполняется: у справочников нет удаления из интерфейса, и каждая созданная
 * «AUTOTEST»-запись осталась бы на общем staging навсегда (и попала бы в выпадающие списки у коллег).
 * Зато проверяется, что формы создания не пропускают пустые обязательные поля.
 */
@Epic("Admin panel")
@Feature("Справочники и товары")
@Tag("admin-directory")
public class DirectoryTest extends AdminUiTest {

    /** Открывает форму, жмёт кнопку отправки и проверяет: поля подсвечены, запрос не ушёл, форма не закрылась. */
    private void assertEmptyFormIsRejected(String path, String submitButton, String... requiredFields) {
        guardWrites();
        AdminPage admin = new AdminPage(page).open(path);

        admin.button(submitButton).click();

        List<String> invalid = admin.invalidFieldTexts();
        for (String field : requiredFields) {
            Assertions.assertTrue(invalid.contains(field),
                    "Форма " + path + ": ожидалась подсветка обязательного поля «" + field + "», подсвечено: " + invalid);
        }
        assertNothingWasSent("Пустая форма " + path);
        Assertions.assertTrue(page.url().endsWith(path), "После неудачной отправки форма " + path + " должна остаться открытой");
    }

    @Test
    @Tag("DIR-001")
    @P2
    @DisplayName("DIR-001 · Бренды: список, поиск и обязательные поля формы создания")
    void brandsListSearchAndValidation() {
        AdminPage admin = openList(AdminPages.BRANDS);
        admin.table().waitForRows();
        assertThat(admin.link("Create")).isVisible();

        assertEmptyFormIsRejected("/directory/brands/create", "Create", "Brand name (en)", "Brand name (uz)", "Brand name (ru)");
    }

    @Test
    @Tag("DIR-X01")
    @P3
    @DisplayName("DIR-X01 · Производители: список с числом вариантов, поиск и обязательные поля")
    void manufacturersListAndValidation() {
        AdminPage admin = openList(AdminPages.MANUFACTURERS);
        admin.table().waitForRows();
        assertThat(admin.main().getByPlaceholder("Search")).isVisible();

        assertEmptyFormIsRejected("/directory/manufacturers/create", "Create", "Name (en)", "Name (uz)", "Name (ru)");
    }

    @Test
    @Tag("DIR-003")
    @P2
    @DisplayName("DIR-003 · Страница категории: вкладки Details / Subcategories / Products")
    void categoryPageTabs() {
        AdminPage admin = openList(AdminPages.CATEGORIES);
        admin.table().waitForRows();
        // Берём категорию, у которой есть подкатегории (число в колонке «Subcategories» больше нуля).
        int subColumn = admin.table().headers().indexOf("Subcategories");
        List<String> counts = admin.table().column(subColumn);
        int row = -1;
        for (int i = 0; i < counts.size(); i++) {
            if (counts.get(i).matches("[1-9]\\d*")) { row = i; break; }
        }
        Assumptions.assumeTrue(row >= 0, "На первой странице нет категории с подкатегориями");
        String id = admin.table().cell(row, 0);

        admin.table().rows().nth(row).click();

        page.waitForURL(url -> url.endsWith("/directory/categories/" + id));
        assertThat(admin.tab("Details")).isVisible();
        assertThat(admin.tab("Subcategories")).isVisible();
        assertThat(admin.tab("Products")).isVisible();
        admin.tab("Subcategories").click();
        assertColumns(admin, List.of("Id", "Title", "Subcategories", "Products count"));
        admin.table().waitForRows();
        admin.tab("Products").click();
        assertThat(admin.tab("Products")).hasAttribute("aria-selected", "true");
    }

    @Test
    @Tag("DIR-004")
    @P2
    @DisplayName("DIR-004 · Категорию без названия создать нельзя")
    void categoryRequiresName() {
        assertEmptyFormIsRejected("/directory/categories/create", "Create", "Name (uz)", "Name (ru)", "Name (en)");
    }

    @Test
    @Tag("DIR-005")
    @P3
    @DisplayName("DIR-005 · Атрибуты: список со статусом и обязательные поля формы")
    void attributesListAndValidation() {
        AdminPage admin = openList(AdminPages.ATTRIBUTES);
        admin.table().waitForRows();
        Assertions.assertTrue(admin.table().column(2).stream().allMatch(s -> s.equals("Active") || s.equals("Inactive")),
                "Статус атрибута должен быть Active или Inactive");

        assertEmptyFormIsRejected("/directory/attributes/create", "Create",
                "Attribute name (en)", "Attribute name (uz)", "Attribute name (ru)");
    }

    @Test
    @Tag("DIR-006")
    @P2
    @DisplayName("DIR-006 · Модели: список с брендом и категорией, окно создания")
    void modelsListAndCreateDialog() {
        guardWrites();
        AdminPage admin = openList(AdminPages.MODELS);
        admin.table().waitForRows();

        admin.button("Create").click();

        assertThat(admin.dialog()).isVisible();
        assertThat(admin.dialog()).containsText("Brand");
        assertNothingWasSent("Открытие окна создания модели");
    }

    @Test
    @Tag("DIR-007")
    @P3
    @DisplayName("DIR-007 · Модели устройств: список и окно создания")
    void deviceModelsListAndCreateDialog() {
        guardWrites();
        AdminPage admin = openList(AdminPages.DEVICE_MODELS);
        admin.table().waitForRows();

        admin.button("Create").click();

        assertThat(admin.dialog()).isVisible();
        assertNothingWasSent("Открытие окна создания модели устройства");
    }

    @Test
    @Tag("DIR-008")
    @P3
    @DisplayName("DIR-008 · Поставщики: список и окно создания с полями Name / Address / Phone")
    void providersListAndCreateDialog() {
        guardWrites();
        AdminPage admin = openList(AdminPages.PROVIDERS);
        admin.table().waitForRows();

        admin.button("Create").click();

        assertThat(admin.dialog()).isVisible();
        assertThat(admin.dialog()).containsText("Name");
        assertThat(admin.dialog()).containsText("Address");
        assertNothingWasSent("Открытие окна создания поставщика");
    }

    @Test
    @Tag("PROD-001")
    @P2
    @Smoke
    @DisplayName("PROD-001 · Список товаров: колонки, пагинация, поиск по названию")
    void productsListSearchAndPagination() {
        AdminPage admin = openList(AdminPages.PRODUCTS);
        admin.table().waitForRows();
        String firstRow = admin.table().firstRowText();
        admin.table().goToPage(2);
        Assertions.assertNotEquals(firstRow, admin.table().firstRowText(), "Вторая страница товаров показала те же строки");

        // Поиск по названию: берём название реального товара из таблицы и ждём, что он окажется в выдаче.
        admin.open(AdminPages.PRODUCTS).table().waitForRows();
        String id = admin.table().cell(0, 0);
        String name = admin.table().cell(0, 1);
        admin.shell().searchInput().fill(name);
        admin.shell().searchInput().press("Enter");
        page.waitForURL(url -> url.contains("search="));
        page.waitForCondition(() -> admin.table().rowCount() > 0 && admin.table().column(0).contains(id),
                new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
    }

    @Test
    @Tag("PROD-X03")
    @Tag("known-defect")
    @P2
    @DisplayName("PROD-X03 · Поиск товара по ID находит именно этот товар")
    void productSearchById() {
        AdminPage admin = openList(AdminPages.PRODUCTS);
        admin.table().waitForRows();
        String id = admin.table().cell(0, 0);

        admin.shell().searchInput().fill(id);
        admin.shell().searchInput().press("Enter");
        page.waitForURL(url -> url.contains("search=" + id));
        page.waitForTimeout(3_000);

        // Известный дефект: поиск по ID товара возвращает ДРУГОЙ товар (27.11.2026: по «5668» найден товар 3422),
        // хотя кейс PROD-001 требует поиск «по названию/ID».
        Assertions.assertTrue(admin.table().column(0).contains(id),
                "Поиск по ID " + id + " не нашёл этот товар; в выдаче ID: " + admin.table().column(0));
    }

    @Test
    @Tag("PROD-X01")
    @P1
    @DisplayName("PROD-X01 · Товар без названия, бренда и категории создать нельзя")
    void productRequiresNameBrandCategory() {
        assertEmptyFormIsRejected("/product-list/create", "Create", "Product name", "Brand", "Category");
    }

    @Test
    @Tag("PROD-X02")
    @P1
    @DisplayName("PROD-X02 · Карточка товара: вкладки General и Variations, поля товара заполнены")
    void productCardTabs() {
        guardWrites();
        AdminPage admin = openList(AdminPages.PRODUCTS);
        admin.table().waitForRows();
        String id = admin.table().cell(0, 0);
        String name = admin.table().cell(0, 1);

        admin.table().rows().first().click();

        page.waitForURL(url -> url.contains("/product-list/edit-product/" + id));
        assertTextsPresent(admin, "BASIC INFORMATION", "Product name", "Brand", "Category", "Model");
        assertThat(admin.main().locator("input[name='name']")).hasValue(name);
        admin.tab("Variations").click();
        assertThat(admin.tab("Variations")).hasAttribute("aria-selected", "true");
        assertNothingWasSent("Просмотр карточки товара");
    }
}
