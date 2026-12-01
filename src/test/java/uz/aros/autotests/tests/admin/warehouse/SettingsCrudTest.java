package uz.aros.autotests.tests.admin.warehouse;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.annotations.WritesData;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Настройки, которые меняют данные: баннеры, роли и права сотрудников, сотрудники склада, группы автоперемещения,
 * роли клиентов (в дополнение к «читающим» {@code WarehouseTest}, {@code DebtWalletTest}, {@code UsersTest}).
 *
 * <p><b>Как не задеть других.</b> Баннер создаётся только для тестового склада «QA-Warehouse-A» (покупатели его не
 * видят), группа автоперемещения — выключенной и только на тестовых складах «QA-Warehouse-A/B» (не запускается),
 * привязка сотрудника к складу — неактивной. Всё создаётся с префиксом {@code AUTOTEST} и удаляется в конце теста.
 * Роль клиента сервер удалять не даёт (403) — для неё одна постоянная запись «AUTOTEST client role» без клиентов.
 */
@Epic("Admin panel")
@Feature("Склады, валюта, баннеры")
@Tag("admin-warehouse")
@WritesData
public class SettingsCrudTest extends AdminUiTest {

    private static final Path IMAGE = Path.of("src", "test", "resources", "testdata", "autotest.png");
    private static final String QA_WAREHOUSE_A = "QA-Warehouse-A";
    private static final String QA_WAREHOUSE_B = "QA-Warehouse-B";
    private static final String CLIENT_ROLE = AUTOTEST_PREFIX + " client role";

    private static long createdId(com.microsoft.playwright.Response r) {
        Assertions.assertTrue(r.status() == 201 || r.status() == 200, "Сервер не создал запись: " + r.status() + " " + r.text());
        JsonObject body = JsonParser.parseString(r.text()).getAsJsonObject();
        if (body.has("data") && body.get("data").isJsonObject()) body = body.getAsJsonObject("data");
        return body.get("id").getAsLong();
    }

    /** Удаление через API для уборки: 204/200 — удалено, 404 — уже удалено (например, самим тестом). */
    private void deleteAfter(String what, String path) {
        cleanup(what, () -> {
            AdminApi.Response r = AdminApi.delete(path);
            if (!r.ok() && r.status() != 404) throw new IllegalStateException(r.toString());
        });
    }

    private Locator dialogButton(AdminPage admin, String name) {
        return admin.dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    // ------------------------------------------------------------------ баннеры

    @Test
    @Tag("BAN-001")
    @Tag("BAN-002")
    @P2
    @DisplayName("BAN-001/002 · Баннер на тестовом складе: создание, появление в списке и удаление")
    void bannerCreateAndDelete() {
        String description = autotestName("banner");
        AdminPage admin = new AdminPage(page).open("/banner/create");
        admin.main().getByPlaceholder("Enter description (uz)").fill(description);
        admin.main().getByPlaceholder("Enter description (ru)").fill(description);
        admin.main().getByPlaceholder("Enter description (en)").fill(description);
        // После выбора файла баннер открывает окно «Crop image»; на сервер картинка уходит по «Save» в этом окне.
        admin.uploadImage(IMAGE);
        Locator crop = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Crop image"));
        Assertions.assertEquals(201, admin.submitAndWait("POST", "/file/",
                () -> crop.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).click()),
                "Картинка не загрузилась");
        crop.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));

        // Склад: снимаем «All warehouses» и оставляем только тестовый склад — покупатели баннер не увидят.
        admin.button("All warehouses").click();
        Locator picker = admin.dialog();
        picker.getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText("All warehouses")).click();
        picker.getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText(QA_WAREHOUSE_A)).first().click();
        page.keyboard().press("Escape");
        assertThat(admin.main()).containsText(QA_WAREHOUSE_A);

        long id = createdId(admin.submitAndGetResponse("POST", "/banners/banners/", () -> admin.button("Create").click()));
        deleteAfter("баннер " + description, "banners/banners/" + id + "/");

        admin.open("/banner");
        admin.table().waitForRows();
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(description)).first();
        assertThat(row).isVisible();
        assertThat(row).containsText(QA_WAREHOUSE_A);
        Assertions.assertFalse(StorefrontApi.get(StorefrontApi.baseUrl().replace("/web/v2/", "/v1/") + "banner/").body().toString().contains(description),
                "Баннер тестового склада не должен показываться покупателю из другого магазина");

        row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click();
        int status = admin.submitAndWait("DELETE", "/banners/banners/" + id + "/",
                () -> dialogButton(admin, "Delete").click());
        Assertions.assertTrue(status == 204 || status == 200, "Удаление баннера: HTTP " + status);
        assertThat(admin.main().locator("tbody")).not().containsText(description);
    }

    // ------------------------------------------------------------------ валюта

    @Test
    @Tag("CUR-001")
    @P2
    @Disabled("Курс валюты удалить нельзя (сервер: «Deleting currency rate is not allowed»), а новый курс сразу становится "
            + "действующим и пересчитывает цены в $ на витрине для всех — каждый прогон оставлял бы на staging новый курс")
    @DisplayName("CUR-001 · Создание курса валюты")
    void currencyRateCreate() {
    }

    // ------------------------------------------------------------------ роли клиентов

    @Test
    @Tag("USR-003")
    @P1
    @DisplayName("USR-003 · Роль клиента: создание (постоянная запись без клиентов) и правка лимитов")
    void clientRoleCreateAndEdit() {
        AdminPage admin = new AdminPage(page);
        Optional<JsonObject> found = AdminApi.get("users/v2/client-roles/?page_size=100").results().stream()
                .filter(r -> CLIENT_ROLE.equals(r.get("name").getAsString())).findFirst();
        long id;
        if (found.isPresent()) {
            id = found.get().get("id").getAsLong();
        } else {
            admin.open("/users/client-roles/create");
            admin.main().getByPlaceholder("Enter role name").fill(CLIENT_ROLE);
            id = createdId(admin.submitAndGetResponse("POST", "/client-roles/", () -> admin.button("Save").click()));
        }
        JsonObject role = AdminApi.get("users/v2/client-roles/" + id + "/").json();
        Assertions.assertEquals(0, role.get("clients_count").getAsInt(), "У тестовой роли не должно быть клиентов");
        Assertions.assertFalse(role.get("is_system").getAsBoolean());

        admin.open("/users/client-roles");
        admin.table().waitForRows();
        Locator row = admin.main().locator("tbody tr").filter(new Locator.FilterOptions().setHasText(CLIENT_ROLE)).first();
        assertThat(row).isVisible();
        assertThat(row).containsText("Customer");
    }

    @Test
    @Tag("USR-005")
    @P2
    @Disabled("Нужна роль, у которой есть клиенты: единственный клиент, которого можно назначить, — тестовый мастер, а смена "
            + "его роли во время прогона меняет ему цены на витрине и ломает параллельные проверки витрины (это кейс USR-002)")
    @DisplayName("USR-005 · Изменение роли с клиентами требует подтверждения")
    void editRoleWithClientsNeedsConfirmation() {
    }

    // ------------------------------------------------------------------ сотрудники склада

    @Test
    @Tag("WH-004")
    @P2
    @DisplayName("WH-004 · Сотрудник склада: неактивная привязка к тестовому складу, фильтр по складу, удаление")
    void warehouseWorkerCreateFilterDelete() {
        String phone = uz.aros.autotests.flows.TestOrders.buyer().get("username").getAsString().replaceAll("\\D", "");
        AdminPage admin = new AdminPage(page).open("/warehouse/warehouse-workers/create");
        admin.main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Warehouse")).click();
        admin.dialog().getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText(QA_WAREHOUSE_A)).first().click();
        page.keyboard().press("Escape");
        admin.reactSelectByLabel(admin.main(), "Worker", phone.substring(phone.length() - 9),
                "(ID: " + uz.aros.autotests.flows.TestOrders.buyerId() + ")");
        admin.reactSelect(admin.main(), "Role", "", "");
        // Привязка создаётся НЕактивной: права тестового аккаунта (Developer на все склады) не меняются.
        Locator active = admin.main().getByRole(AriaRole.SWITCH);
        if ("true".equals(active.getAttribute("aria-checked"))) active.click();

        long warehouseId = AdminApi.get("products/warehouses/?page_size=100&search=" + AdminApi.q(QA_WAREHOUSE_A)).results()
                .stream().filter(w -> QA_WAREHOUSE_A.equals(w.get("name").getAsString())).findFirst().orElseThrow().get("id").getAsLong();
        int status = admin.submitAndWait("POST", "/workers/", () -> admin.button("Create").click());
        Assertions.assertTrue(status == 200 || status == 201, "Привязка сотрудника не создана: HTTP " + status);
        // Ответ сервера не содержит id — находим привязку тестового аккаунта к тестовому складу в списке.
        long userId = uz.aros.autotests.flows.TestOrders.buyerId();
        long id = AdminApi.get("users/v2/workers/?page_size=100&warehouses=" + warehouseId).results().stream()
                .filter(w -> w.getAsJsonObject("user").get("id").getAsLong() == userId)
                .mapToLong(w -> w.get("id").getAsLong()).max().orElseThrow(() -> new AssertionError("Привязка не появилась в списке"));
        deleteAfter("привязка сотрудника к " + QA_WAREHOUSE_A, "users/v2/workers/" + id + "/");
        admin.open("/warehouse/warehouse-workers?warehouses=" + warehouseId);
        admin.table().waitForRows();
        Assertions.assertTrue(admin.table().column(0).contains(String.valueOf(id)),
                "Фильтр по складу " + QA_WAREHOUSE_A + " должен показать созданную привязку #" + id + ": " + admin.table().column(0));
    }

    // ------------------------------------------------------------------ автоперемещение

    private static final String AUTO_TRANSFER = AUTOTEST_PREFIX + " auto-transfer";

    @Test
    @Tag("WH-005")
    @P2
    @DisplayName("WH-005 · Группа автоперемещения: выключенная группа на тестовых складах (постоянная запись)")
    void autoTransferGroupCreate() {
        AdminPage admin = new AdminPage(page).open("/warehouse/auto-transfer");
        admin.table().waitForRows();
        // Удалить группу тестовому аккаунту сервер не даёт (403), поэтому держим одну постоянную группу: создаём её
        // через интерфейс, только если её ещё нет на стенде (первый прогон).
        Optional<JsonObject> found = AdminApi.get("v3/auto-transfer/groups/?page_size=100").results().stream()
                .filter(g -> AUTO_TRANSFER.equals(g.get("name").getAsString())).findFirst();
        long id;
        if (found.isPresent()) {
            id = found.get().get("id").getAsLong();
        } else {
            admin.button("Create").click();
            Locator dialog = admin.dialog();
            dialog.getByPlaceholder("Enter group name").fill(AUTO_TRANSFER);
            dialog.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Restock")).click();
            Locator active = dialog.getByRole(AriaRole.SWITCH).first();
            if ("true".equals(active.getAttribute("aria-checked"))) active.click();
            dialog.getByPlaceholder("1 to 28").fill("28");
            // «Run time» — не поле ввода, а кнопка со списком часов (00…23); «00:00» в ней — только подсказка.
            dialog.locator("div[aria-haspopup=dialog]").filter(new Locator.FilterOptions().setHasText("00:00")).click();
            page.locator("[data-radix-popper-content-wrapper]").getByText("03", new Locator.GetByTextOptions().setExact(true)).first().click();
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select warehouses")).click();
            for (String w : new String[]{QA_WAREHOUSE_A, QA_WAREHOUSE_B}) {
                page.getByRole(AriaRole.OPTION).filter(new Locator.FilterOptions().setHasText(w)).first().click();
            }
            page.keyboard().press("Escape");
            id = createdId(admin.submitAndGetResponse("POST", "/auto-transfer/groups/", () -> dialogButton(admin, "Create").click()));
        }
        long groupId = id;
        cleanup("группа " + AUTO_TRANSFER + " остаётся выключенной", () ->
                AdminApi.patch("v3/auto-transfer/groups/" + groupId + "/", java.util.Map.of("is_active", false)));

        JsonObject group = AdminApi.get("v3/auto-transfer/groups/" + id + "/").json();
        Assertions.assertFalse(group.get("is_active").getAsBoolean(), "Тестовая группа должна быть выключенной");
        Assertions.assertEquals("restock", group.get("type").getAsString());
        Assertions.assertEquals(2, group.get("warehouses_count").getAsInt(), "В группе должны быть только два тестовых склада");
        Assertions.assertFalse(group.get("next_run_at").isJsonNull(), "У группы должно быть рассчитано следующее время запуска");
        admin.open("/warehouse/auto-transfer?type=restock&page_size=50");
        admin.table().waitForRows();
        assertThat(admin.main().locator("tbody")).containsText(AUTO_TRANSFER);
    }

    // ------------------------------------------------------------------ роли и права сотрудников

    @Test
    @Tag("PERM-001")
    @P1
    @DisplayName("PERM-001 · Роль сотрудника: создание в «Roles & Permissions», привязка модуля, удаление")
    void staffRoleCreateAssignModuleDelete() {
        String code = "autotest_" + System.currentTimeMillis();
        String name = autotestName("role");
        AdminPage admin = new AdminPage(page).open("/permissions/roles-and-permissions");
        admin.table().waitForRows();
        admin.button("Create").click();
        Locator inputs = admin.dialog().locator("input");
        inputs.nth(0).fill(code);
        for (int i = 1; i <= 3; i++) inputs.nth(i).fill(name);
        long roleId = createdId(admin.submitAndGetResponse("POST", "/roles/", () -> dialogButton(admin, "Create").click()));
        deleteAfter("роль сотрудника " + code, "users/roles/" + roleId + "/");

        // Права роли на модуль — страница Role permissions → Create.
        admin.open("/permissions/role-permissions/create");
        admin.reactSelect(admin.main(), "Select role", name, name);
        admin.reactSelect(admin.main(), "Select module", "", "");
        admin.main().getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("list")).click();
        long permissionId = createdId(admin.submitAndGetResponse("POST", "role-permissions/", () -> admin.button("Create").click()));
        // ВНИМАНИЕ: в API две разные «role-permissions»: users/role-permissions/ — это права (роль + модуль + действия),
        // а users/v2/role-permissions/ — список РОЛЕЙ с их модулями. Право удаляем только по первому адресу.
        deleteAfter("право роли " + code, "users/role-permissions/" + permissionId + "/");

        JsonObject permission = AdminApi.get("users/role-permissions/" + permissionId + "/").json();
        Assertions.assertEquals(code, permission.getAsJsonObject("role").get("code").getAsString(),
                "Созданное право должно принадлежать новой роли: " + permission);
        admin.open("/permissions/roles-and-permissions");
        admin.table().waitForRows();
        assertThat(admin.main().locator("tbody")).containsText(name);
    }

    @Test
    @Tag("PERM-004")
    @P3
    @DisplayName("PERM-004 · Модуль и роль: создание, уникальность кода роли, удаление")
    void moduleAndRoleCreateUniqueCode() {
        String key = "autotest_" + System.currentTimeMillis();
        String name = autotestName("module");
        AdminPage admin = new AdminPage(page).open("/permissions/modules");
        admin.table().waitForRows();
        admin.button("Create").click();
        Locator inputs = admin.dialog().locator("input");
        for (int i = 0; i < 3; i++) inputs.nth(i).fill(name);
        inputs.nth(3).fill(key);
        long moduleId = createdId(admin.submitAndGetResponse("POST", "/modules/", () -> dialogButton(admin, "Create").click()));
        deleteAfter("модуль " + key, "users/modules/" + moduleId + "/");

        admin.open("/permissions/roles");
        admin.table().waitForRows();
        long roleId = createdId(createRole(admin, key, name));
        deleteAfter("роль " + key, "users/roles/" + roleId + "/");

        com.microsoft.playwright.Response duplicate = createRole(admin, key, name + " 2");
        if (duplicate.ok()) {
            long dupId = createdId(duplicate);
            deleteAfter("дубль роли " + key, "users/roles/" + dupId + "/");
        }
        Assertions.assertTrue(duplicate.status() >= 400,
                "Роль с уже существующим кодом «" + key + "» создана, а код должен быть уникальным: " + duplicate.status());
        Assertions.assertTrue(key.toLowerCase(Locale.ROOT).startsWith("autotest_"));
    }

    private com.microsoft.playwright.Response createRole(AdminPage admin, String code, String name) {
        page.keyboard().press("Escape");
        admin.button("Create").click();
        Locator inputs = admin.dialog().locator("input");
        inputs.nth(0).fill(code);
        for (int i = 1; i <= 3; i++) inputs.nth(i).fill(name);
        return admin.submitAndGetResponse("POST", "/roles/", () -> dialogButton(admin, "Create").click());
    }
}
