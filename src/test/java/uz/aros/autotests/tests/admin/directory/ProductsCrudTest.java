package uz.aros.autotests.tests.admin.directory;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.WritesData;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.playwrightsupport.AdminApi;

import java.util.Map;
import java.util.Optional;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Товары (Products): создание и правка товара, создание, дубль и перенос варианта — в дополнение к «читающему»
 * {@link DirectoryTest}.
 *
 * <p><b>Данные.</b> Товар сервер удалять запрещает, поэтому заведены две ПОСТОЯННЫЕ тестовые записи: «AUTOTEST product»
 * (категория «Display Glass (OCA)») и «AUTOTEST product 2» (категория «Power Banks»), обе — с брендом
 * «AUTOTEST brand» и без вариантов в наличии (на витрине не показываются). Тест находит их, а на чистом стенде —
 * создаёт через форму (это и есть проверка создания товара, PROD-003). Варианты удалять можно: каждый тест создаёт
 * свой вариант «AUTOTEST…», выключает ему «Available» и удаляет его в конце.
 */
@Epic("Admin panel")
@Feature("Справочники и товары")
@Tag("admin-directory")
@WritesData
public class ProductsCrudTest extends AdminUiTest {

    static final String PRODUCT = AUTOTEST_PREFIX + " product";
    static final String PRODUCT_2 = AUTOTEST_PREFIX + " product 2";

    /** Постоянный тестовый товар: найти по точному названию, а если его нет — создать через форму. */
    private long productFixture(AdminPage admin, String name, String category) {
        Optional<JsonObject> found = AdminApi.get("products/?page_size=50&search=" + AdminApi.q(name)).results().stream()
                .filter(p -> name.equals(p.get("name").getAsString())).findFirst();
        if (found.isPresent()) return found.get().get("id").getAsLong();

        long brand = DirectoryCrudTest.brandFixture(admin);
        admin.open("/product-list/create");
        admin.main().getByPlaceholder("Enter product name").fill(name);
        admin.reactSelectByLabel(admin.main(), "Brand", DirectoryCrudTest.BRAND, DirectoryCrudTest.BRAND);
        admin.main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select category")).click();
        Locator picker = page.locator("[data-radix-popper-content-wrapper]");
        picker.locator("input").fill(category);
        picker.getByText(category, new Locator.GetByTextOptions().setExact(true)).first().click();
        Assertions.assertEquals(201, admin.submitAndWait("POST", "/file/", () -> admin.uploadImage(DirectoryCrudTest.IMAGE)));
        int status = admin.submitAndWait("POST", "admin/products/", () -> admin.button("Create").click());
        Assertions.assertEquals(201, status, "Товар «" + name + "» не создан");
        Assertions.assertTrue(brand > 0);
        return AdminApi.get("products/?page_size=50&search=" + AdminApi.q(name)).results().stream()
                .filter(p -> name.equals(p.get("name").getAsString())).findFirst()
                .orElseThrow(() -> new AssertionError("Созданный товар «" + name + "» не нашёлся")).get("id").getAsLong();
    }

    /**
     * Заполняет форму нового варианта товара {@code productId} и нажимает «Create»; возвращает ответ сервера.
     * Название для чека (Check name) оставляем пустым — его должен сгенерировать сервер.
     */
    private com.microsoft.playwright.Response submitVariant(AdminPage admin, long productId, String manufacturer) {
        admin.open("/product-list/edit-product/" + productId + "/add-variant");
        admin.main().locator("input[name=name_en]").waitFor();
        // Названия варианта форма подставляет из бренда и модели товара; у тестового товара модели нет — пишем сами.
        for (String lang : new String[]{"uz", "ru", "en"}) {
            Locator field = admin.main().locator("input[name=name_" + lang + "]");
            if (field.inputValue().isBlank()) field.fill(AUTOTEST_PREFIX + " variant");
        }
        Assertions.assertEquals(201, admin.submitAndWait("POST", "/file/",
                () -> admin.main().locator("input[type=file]").first().setInputFiles(DirectoryCrudTest.IMAGE)));
        // «Available» выключаем: тестовый вариант не должен попасть в каталог витрины даже на минуту.
        Locator available = admin.main().getByText("Available", new Locator.GetByTextOptions().setExact(true))
                .locator("xpath=following::*[@role='switch'][1]");
        if ("checked".equals(available.getAttribute("data-state"))) available.click();
        admin.reactSelectByLabel(admin.main(), "Manufacturer", manufacturer, manufacturer);
        // Габариты сервер требует в одном из двух вариантов: «высота, длина, ширина + вес 0/1» или «только вес = 1».
        // Форма создания об этом не предупреждает (ошибка приходит только с сервера), а форма РЕДАКТИРОВАНИЯ не пускает
        // нулевые высоту/ширину/длину. Поэтому берём первый вариант: 1 × 1 × 1 см и вес 1 — его принимают обе формы.
        admin.main().getByPlaceholder("Enter weight").fill("1");
        for (String field : new String[]{"Enter height", "Enter width", "Enter length"}) {
            admin.main().getByPlaceholder(field).fill("1");
        }
        admin.main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("+ Add attribute")).click();
        // Поля «Attribute» и «Attribute value» — первые два списка ПОСЛЕ заголовка «Attributes».
        Locator heading = admin.main().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName("Attributes"));
        heading.locator("xpath=following::*[contains(@class,'-control')][1]").click();
        // Названия атрибутов и значений список показывает на узбекском при любом языке интерфейса («Rangi», «Qora»),
        // но ищет и по английскому — поэтому печатаем английское название и берём первый найденный вариант.
        page.keyboard().type("Color");
        page.waitForTimeout(1_500);
        page.getByRole(AriaRole.OPTION).first().click();
        heading.locator("xpath=following::*[contains(@class,'-control')][2]").click();
        page.keyboard().type("Black");
        page.waitForTimeout(1_500);
        page.getByRole(AriaRole.OPTION).first().click();
        return admin.submitAndGetResponse("POST", "/product-variants/", () -> admin.button("Create").click());
    }

    /** Ищет вариант товара, созданный последним, и регистрирует его удаление. */
    private long lastVariantOf(long productId) {
        long id = AdminApi.get("products/product-variants/?product=" + productId + "&page_size=100").results().stream()
                .mapToLong(v -> v.get("id").getAsLong()).max()
                .orElseThrow(() -> new AssertionError("У товара " + productId + " не появилось вариантов"));
        cleanup("вариант #" + id + " тестового товара", () -> {
            AdminApi.Response r = AdminApi.delete("products/product-variants/" + id + "/");
            if (!r.ok() && r.status() != 404) throw new IllegalStateException(r.toString());
        });
        return id;
    }

    /** Производитель для тестовых вариантов — первый из справочника (сам производитель не меняется). */
    private static String anyManufacturer() {
        return AdminApi.get("manufacturer/?page_size=1").results().get(0).get("title").getAsString();
    }

    // ------------------------------------------------------------------ тесты

    @Test
    @Tag("PROD-003")
    @P1
    @DisplayName("PROD-003 · Создание товара (постоянная запись «AUTOTEST product»): товар есть в списке с брендом и категорией")
    void productIsCreatedAndListed() {
        AdminPage admin = new AdminPage(page);
        long id = productFixture(admin, PRODUCT, "Display Glass (OCA)");

        admin.open("/product-list?search=" + AdminApi.q(PRODUCT));
        admin.table().waitForRows();
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHas(page.locator("td:first-child",
                new com.microsoft.playwright.Page.LocatorOptions().setHasText(java.util.regex.Pattern.compile("^" + id + "$"))))).first();
        assertThat(row).containsText(PRODUCT);
        assertThat(row).containsText("Display Glass (OCA)");
        JsonObject product = AdminApi.get("products/" + id + "/").json();
        Assertions.assertTrue(product.toString().contains(DirectoryCrudTest.BRAND), "У товара должен быть бренд " + DirectoryCrudTest.BRAND);
    }

    @Test
    @Tag("PROD-002")
    @P1
    @DisplayName("PROD-002 · Правка товара (вкладка General): новое название сохраняется, потом возвращается исходное")
    void productGeneralEditIsSaved() {
        AdminPage admin = new AdminPage(page);
        long id = productFixture(admin, PRODUCT, "Display Glass (OCA)");
        cleanup("название товара " + PRODUCT, () -> {
            AdminApi.Response r = AdminApi.patch("products/" + id + "/", Map.of("name", PRODUCT, "name_uz", PRODUCT, "name_ru", PRODUCT, "name_en", PRODUCT));
            if (!r.ok()) throw new IllegalStateException(r.toString());
        });
        String renamed = autotestName("product");

        admin.open("/product-list/edit-product/" + id);
        Locator name = admin.main().locator("input[name='name']");
        assertThat(name).hasValue(PRODUCT);
        name.fill(renamed);
        page.keyboard().press("Tab");
        Assertions.assertEquals(200, admin.submitAndWait("PATCH", "/products/" + id + "/", () -> admin.button("Save").click()));

        admin.open("/product-list/edit-product/" + id);
        assertThat(admin.main().locator("input[name='name']")).hasValue(renamed);
    }

    @Test
    @Tag("PROD-004")
    @P1
    @DisplayName("PROD-004 · Создание варианта: атрибут Color, производитель, габариты, «Available» выключен")
    void variantIsCreatedWithGeneratedCheckName() {
        AdminPage admin = new AdminPage(page);
        long product = productFixture(admin, PRODUCT, "Display Glass (OCA)");

        com.microsoft.playwright.Response r = submitVariant(admin, product, anyManufacturer());
        Assertions.assertEquals(201, r.status(), "Вариант не создан: " + r.text());
        long variant = lastVariantOf(product);

        JsonObject saved = AdminApi.get("products/product-variants/" + variant + "/").json();
        Assertions.assertEquals(product, saved.get("product").getAsLong(), "Вариант должен принадлежать тестовому товару");
        Assertions.assertFalse(saved.get("is_available").getAsBoolean(), "Выключенный «Available» должен сохраниться");
        Assertions.assertTrue(saved.has("attribute_values") && saved.getAsJsonArray("attribute_values").size() > 0,
                "У варианта должно сохраниться значение атрибута «Color»: " + saved.get("attribute_values"));
    }

    @Test
    @Tag("PROD-X04")
    @Tag("known-defect")
    @P2
    @DisplayName("PROD-X04 · Пустое «Check name» нового варианта генерируется автоматически")
    void emptyCheckNameIsGenerated() {
        AdminPage admin = new AdminPage(page);
        long product = productFixture(admin, PRODUCT, "Display Glass (OCA)");
        Assertions.assertEquals(201, submitVariant(admin, product, anyManufacturer()).status(), "Вариант не создан");
        long variant = lastVariantOf(product);

        // Дефект 30.11.2026: по кейсу PROD-004 пустое «Check name» должно заполняться автоматически, но и сервер
        // (check_name = null), и форма варианта оставляют его пустым — так же у существующих вариантов.
        JsonObject saved = AdminApi.get("products/product-variants/" + variant + "/").json();
        Assertions.assertTrue(!saved.get("check_name").isJsonNull() && !saved.get("check_name").getAsString().isBlank(),
                "Пустой Check name должен генерироваться автоматически, а сохранён: " + saved.get("check_name"));
    }

    @Test
    @Tag("PROD-005")
    @P2
    @DisplayName("PROD-005 · Дубль варианта (те же атрибуты и производитель) создать нельзя")
    void duplicateVariantIsRejected() {
        AdminPage admin = new AdminPage(page);
        long product = productFixture(admin, PRODUCT, "Display Glass (OCA)");
        String manufacturer = anyManufacturer();
        Assertions.assertEquals(201, submitVariant(admin, product, manufacturer).status(), "Первый вариант не создан");
        lastVariantOf(product);

        com.microsoft.playwright.Response duplicate = submitVariant(admin, product, manufacturer);
        if (duplicate.status() == 201) {
            lastVariantOf(product);
        }
        Assertions.assertTrue(duplicate.status() >= 400,
                "Вариант с теми же атрибутами и производителем создан повторно, а должна быть ошибка уникальности: " + duplicate.status());
    }

    @Test
    @Tag("PROD-006")
    @P2
    @DisplayName("PROD-006 · Перенос варианта к другому товару (Parent product) с предупреждением о смене категории")
    void variantMovesToAnotherProduct() {
        AdminPage admin = new AdminPage(page);
        long from = productFixture(admin, PRODUCT, "Display Glass (OCA)");
        long to = productFixture(admin, PRODUCT_2, "Power Banks");
        Assertions.assertEquals(201, submitVariant(admin, from, anyManufacturer()).status(), "Вариант для переноса не создан");
        long variant = lastVariantOf(from);

        admin.open("/product-list/edit-product/" + from + "/edit-variant/" + variant);
        admin.main().locator("input[name=name_en]").waitFor();
        admin.reactSelectByAriaLabel(admin.main(), "Parent product", PRODUCT_2, PRODUCT_2);
        assertThat(admin.main().getByText("Parent product", new Locator.GetByTextOptions().setExact(true)).locator("xpath=.."))
                .containsText(PRODUCT_2);
        Locator warning = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("will be moved to"));
        // Первый клик по «Save» после выбора в списке иногда уходит только на закрытие списка — жмём, пока не откроется окно.
        for (int attempt = 0; attempt < 3 && !warning.isVisible(); attempt++) {
            admin.button("Save").click();
            page.waitForTimeout(1_000);
        }
        assertThat(warning).containsText(PRODUCT_2);
        assertThat(warning).containsText("Display Glass (OCA) → Power Banks");
        Assertions.assertEquals(200, admin.submitAndWait("PATCH", "/product-variants/" + variant + "/",
                () -> warning.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Move").setExact(true)).click()));

        JsonObject moved = AdminApi.get("products/product-variants/" + variant + "/").json();
        Assertions.assertTrue(moved.toString().contains("\"product\":" + to) || moved.toString().contains("\"id\":" + to),
                "Вариант должен принадлежать товару «" + PRODUCT_2 + "» (#" + to + "): " + moved);
    }

    @Test
    @Tag("PROD-007")
    @P2
    @Disabled("В форме товара нет поля «Type», а у категорий staging нет типов (material_type пуст у всех 245 категорий) — "
            + "сценарий «подкатегория с обязательным Type» сейчас воспроизвести нельзя; уточнить у аналитика")
    @DisplayName("PROD-007 · Обязательный Type у подкатегории с типами")
    void typeIsRequiredForTypedSubcategory() {
    }
}
