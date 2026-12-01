package uz.aros.autotests.tests.admin.directory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.WritesData;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Справочники (Directory): создание, правка и удаление записей — в дополнение к «читающему» {@link DirectoryTest}.
 *
 * <p><b>Что можно удалить, а что нет (проверено на staging 30.11.2026).</b> Категории, производители и модели устройств
 * удаляются — тесты создают запись «AUTOTEST … &lt;время&gt;» и удаляют её в конце. А вот бренды, атрибуты и модели
 * сервер удалять запрещает («Delete operation is not permitted for this resource»), удаление поставщика падает с 500.
 * Атрибут после теста выключается — выключенный атрибут исчезает отовсюду, это и есть уборка. Для брендов, моделей и
 * поставщиков, чтобы не оставлять по новой записи за каждый прогон, заведено по ОДНОЙ постоянной тестовой записи:
 * «AUTOTEST brand», «AUTOTEST model», «AUTOTEST provider». Тест находит её, а если её нет
 * (первый прогон на чистом стенде) — создаёт через интерфейс; дальше проверяет правку/поиск/использование и
 * возвращает запись в исходный вид.
 */
@Epic("Admin panel")
@Feature("Справочники и товары")
@Tag("admin-directory")
@WritesData
public class DirectoryCrudTest extends AdminUiTest {

    static final Path IMAGE = Path.of("src", "test", "resources", "testdata", "autotest.png");

    static final String BRAND = AUTOTEST_PREFIX + " brand";
    static final String MODEL = AUTOTEST_PREFIX + " model";
    static final String PROVIDER = AUTOTEST_PREFIX + " provider";

    /** Записи списка {@code listPath}, у которых поле {@code field} точно равно {@code value}. */
    static List<JsonObject> findExact(String listPath, String field, String value) {
        return AdminApi.get(listPath + "?page_size=50&search=" + AdminApi.q(value)).results().stream()
                .filter(o -> o.has(field) && !o.get(field).isJsonNull() && value.equals(o.get(field).getAsString())).toList();
    }

    /** id из ответа сервера на создание ({@code {"id": …}}). */
    static long createdId(com.microsoft.playwright.Response r) {
        Assertions.assertEquals(201, r.status(), "Сервер не создал запись: " + r.text());
        return JsonParser.parseString(r.text()).getAsJsonObject().get("id").getAsLong();
    }

    // ------------------------------------------------------------------ постоянные записи

    /** «AUTOTEST brand»: найти, а если нет — создать через форму (название на трёх языках + картинка). */
    static long brandFixture(AdminPage admin) {
        Optional<JsonObject> found = findExact("brand/", "title", BRAND).stream().findFirst();
        if (found.isPresent()) return found.get().get("id").getAsLong();
        admin.open("/directory/brands/create");
        for (String lang : new String[]{"en", "uz", "ru"}) {
            admin.main().locator("input[name=title_" + lang + "]").fill(BRAND);
        }
        Assertions.assertEquals(201, admin.submitAndWait("POST", "/file/", () -> admin.uploadImage(IMAGE)), "Картинка не загрузилась");
        return createdId(admin.submitAndGetResponse("POST", "/brand/", () -> admin.button("Create").click()));
    }

    // ------------------------------------------------------------------ тесты

    @Test
    @Tag("DIR-001")
    @P2
    @DisplayName("DIR-001 · Бренд: правка названия сохраняется, бренд находится поиском и доступен в форме товара")
    void brandEditSearchAndUseInProduct() {
        AdminPage admin = new AdminPage(page);
        long id = brandFixture(admin);
        String renamed = autotestName("brand");
        cleanup("название постоянного бренда " + BRAND, () -> AdminApi.patch("brand/" + id + "/",
                Map.of("title_en", BRAND, "title_uz", BRAND, "title_ru", BRAND)));

        admin.open("/directory/brands/" + id);
        admin.main().locator("input[name=title_en]").fill(renamed);
        Assertions.assertEquals(200, admin.submitAndWait("PATCH", "/brand/" + id + "/", () -> admin.button("Save").click()));

        admin.open("/directory/brands?search=" + AdminApi.q(renamed));
        assertThat(admin.main().locator("tbody")).containsText(renamed);

        guardWrites();
        admin.open("/product-list/create");
        admin.reactSelect(admin.main(), "Select brand", renamed, renamed);
        assertThat(admin.main()).containsText(renamed);
        assertNothingWasSent("Выбор бренда в форме товара");
    }

    @Test
    @Tag("DIR-X02")
    @Tag("known-defect")
    @P3
    @DisplayName("DIR-X02 · Кнопка удаления бренда в списке действительно удаляет бренд")
    void brandDeleteButtonWorks() {
        AdminPage admin = new AdminPage(page);
        long id = brandFixture(admin);
        admin.open("/directory/brands?search=" + AdminApi.q(BRAND));
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(BRAND)).first();

        row.getByRole(AriaRole.BUTTON).click();
        // Дефект 30.11.2026: в списке есть кнопка удаления и окно «Confirm Deletion», но сервер отвечает
        // 400 «Delete operation is not permitted for this resource» — бренд не удаляется. Если удаление починят,
        // тест пройдёт, а постоянный «AUTOTEST brand» будет создан заново при следующем прогоне DIR-001.
        int status = admin.submitAndWait("DELETE", "/brand/" + id + "/",
                () -> admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click());
        Assertions.assertTrue(status >= 200 && status < 300, "Удаление бренда отклонено сервером: HTTP " + status);
    }

    @Test
    @Tag("DIR-002")
    @P1
    @DisplayName("DIR-002 · Категория: создание, появление в каталоге витрины и удаление")
    void categoryCreateShowOnStorefrontAndDelete() {
        String name = autotestName("category");
        AdminPage admin = new AdminPage(page).open("/directory/categories/create");
        admin.main().getByPlaceholder("Enter Name (uz)").fill(name);
        admin.main().getByPlaceholder("Enter Name (ru)").fill(name);
        admin.main().getByPlaceholder("Enter Name (en)").fill(name);

        long id = createdId(admin.submitAndGetResponse("POST", "/products/categories/", () -> admin.button("Create").click()));
        cleanup("категория " + name, () -> {
            AdminApi.Response r = AdminApi.delete("products/categories/" + id + "/");
            if (r.status() != 204 && r.status() != 404) throw new IllegalStateException(r.toString());
        });

        admin.open("/directory/categories?search=" + AdminApi.q(name));
        assertThat(admin.main().locator("tbody")).containsText(name);
        Assertions.assertTrue(StorefrontApi.get("products/categories/").body().toString().contains(name),
                "Новая категория должна появиться в каталоге витрины");

        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(name)).first();
        row.getByRole(AriaRole.BUTTON).click();
        Assertions.assertEquals(204, admin.submitAndWait("DELETE", "/products/categories/" + id + "/",
                () -> admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click()));
        assertThat(admin.main().locator("tbody")).not().containsText(name);
        Assertions.assertFalse(StorefrontApi.get("products/categories/").body().toString().contains(name),
                "Удалённая категория должна исчезнуть из каталога витрины");
    }

    @Test
    @Tag("DIR-005")
    @P3
    @DisplayName("DIR-005 · Атрибут: создание, статус «Active» в списке, правка названия")
    void attributeCreateAndEdit() {
        String name = autotestName("attribute");
        AdminPage admin = new AdminPage(page).open("/directory/attributes/create");
        Locator inputs = admin.main().getByPlaceholder("Enter attribute name");
        for (int i = 0; i < 3; i++) inputs.nth(i).fill(name);
        long id = createdId(admin.submitAndGetResponse("POST", "/products/attributes/", () -> admin.button("Create").click()));
        // Удалять атрибуты сервер запрещает, но неактивный атрибут пропадает отовсюду: из списка, из выбора атрибутов
        // варианта и даже из запроса по id (404). Поэтому уборка — выключить его (is_active=false): для всех
        // пользователей это равносильно удалению. Статус из интерфейса поменять нельзя — только через API.
        cleanup("атрибут " + name + " → неактивный (скрыт отовсюду)", () -> {
            AdminApi.Response r = AdminApi.patch("products/attributes/" + id + "/", Map.of("is_active", false));
            if (!r.ok()) throw new IllegalStateException(r.toString());
        });

        admin.open("/directory/attributes");
        admin.table().waitForRows();
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(name)).first();
        assertThat(row).containsText("Active");

        String renamed = name + " edited";
        admin.open("/directory/attributes/" + id);
        admin.main().getByPlaceholder("Enter attribute name").first().fill(renamed);
        Assertions.assertEquals(200, admin.submitAndWait("PATCH", "/products/attributes/" + id + "/", () -> admin.button("Save").click()));
        Assertions.assertEquals(renamed, AdminApi.get("products/attributes/" + id + "/").json().get("name_en").getAsString());
        assertThat(admin.main()).containsText("Attribute values");
    }

    @Test
    @Tag("DIR-006")
    @P2
    @DisplayName("DIR-006 · Модель: создание (постоянная запись) и запрет дубля в той же паре бренд + категория")
    void modelCreateAndDuplicateIsRejected() {
        AdminPage admin = new AdminPage(page);
        long brand = brandFixture(admin);
        List<JsonObject> existing = findExact("products/product-models/", "title", MODEL);
        Assertions.assertTrue(existing.size() <= 1, "Модель «" + MODEL + "» уже задвоена прошлым прогоном (дубль не запрещён): " + existing);

        admin.open("/directory/models");
        admin.table().waitForRows();
        if (existing.isEmpty()) {
            createdId(openModelDialogAndCreate(admin));
        }
        // Второй раз то же название с тем же брендом: сервер должен отказать.
        com.microsoft.playwright.Response duplicate = openModelDialogAndCreate(admin);
        Assertions.assertTrue(duplicate.status() >= 400,
                "Дубль модели (то же название + бренд) создан, а должен быть запрещён: " + duplicate.status() + " " + duplicate.text());
        Assertions.assertEquals(1, findExact("products/product-models/", "title", MODEL).size(), "Модель задвоилась");
        Assertions.assertTrue(brand > 0);
    }

    private com.microsoft.playwright.Response openModelDialogAndCreate(AdminPage admin) {
        page.keyboard().press("Escape");
        admin.button("Create").click();
        Locator dialog = admin.dialog();
        dialog.locator("input:not([role])").first().fill(MODEL);
        admin.reactSelect(dialog, "Brand", BRAND, BRAND);
        return admin.submitAndGetResponse("POST", "/products/product-models/",
                () -> dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Create").setExact(true)).click());
    }

    @Test
    @Tag("DIR-007")
    @P3
    @DisplayName("DIR-007 · Модель устройства: создание, поиск в списке и удаление")
    void deviceModelCreateAndDelete() {
        String name = autotestName("device");
        AdminPage admin = new AdminPage(page).open("/directory/device-model");
        admin.table().waitForRows();
        admin.button("Create").click();
        admin.dialog().locator("input:not([role])").first().fill(name);

        long id = createdId(admin.submitAndGetResponse("POST", "/device-models/",
                () -> admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Create").setExact(true)).click()));
        cleanup("модель устройства " + name, () -> {
            AdminApi.Response r = AdminApi.delete("device-models/" + id + "/");
            if (r.status() != 204 && r.status() != 404) throw new IllegalStateException(r.toString());
        });

        admin.open("/directory/device-model?search=" + AdminApi.q(name));
        assertThat(admin.main().locator("tbody")).containsText(name);
    }

    @Test
    @Tag("DIR-008")
    @P3
    @DisplayName("DIR-008 · Поставщик: создание (постоянная запись) и выбор в документе прихода")
    void providerCreateAndUseInIncome() {
        AdminPage admin = new AdminPage(page);
        Optional<JsonObject> found = findExact("providers/", "name", PROVIDER).stream().findFirst();
        if (found.isEmpty()) {
            admin.open("/directory/providers");
            admin.table().waitForRows();
            admin.button("Create").click();
            admin.dialog().getByPlaceholder("Enter name").fill(PROVIDER);
            admin.dialog().getByPlaceholder("Enter address").fill("AUTOTEST address");
            admin.dialog().getByPlaceholder("Enter phone number").fill("+998901234567");
            createdId(admin.submitAndGetResponse("POST", "/providers/",
                    () -> admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Create").setExact(true)).click()));
        } else if (!found.get().get("is_active").getAsBoolean()) {
            AdminApi.patch("providers/" + found.get().get("id").getAsLong() + "/", Map.of("is_active", true));
        }

        admin.open("/directory/providers?search=" + AdminApi.q(PROVIDER));
        assertThat(admin.main().locator("tbody")).containsText(PROVIDER);

        guardWrites();
        admin.open("/products-actions/product-income/create");
        admin.reactSelectByLabel(admin.main(), "Provider", PROVIDER, PROVIDER);
        assertNothingWasSent("Выбор поставщика в документе прихода");
    }

    @Test
    @Tag("DIR-X03")
    @P3
    @DisplayName("DIR-X03 · Производитель: создание без картинки и удаление из списка")
    void manufacturerCreateAndDelete() {
        String name = autotestName("manufacturer");
        AdminPage admin = new AdminPage(page).open("/directory/manufacturers/create");
        admin.main().getByPlaceholder("Enter name (en)").fill(name);
        admin.main().getByPlaceholder("Enter name (uz)").fill(name);
        admin.main().getByPlaceholder("Enter name (ru)").fill(name);
        long id = createdId(admin.submitAndGetResponse("POST", "/manufacturer/", () -> admin.button("Create").click()));
        cleanup("производитель " + name, () -> {
            AdminApi.Response r = AdminApi.delete("manufacturer/" + id + "/");
            if (r.status() != 204 && r.status() != 404) throw new IllegalStateException(r.toString());
        });

        admin.open("/directory/manufacturers?search=" + AdminApi.q(name));
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(name)).first();
        assertThat(row).isVisible();
        row.getByRole(AriaRole.BUTTON).click();
        Assertions.assertEquals(204, admin.submitAndWait("DELETE", "/manufacturer/" + id + "/",
                () -> admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click()));
        assertThat(admin.main().locator("tbody")).not().containsText(name);
    }
}
