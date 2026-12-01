package uz.aros.autotests.tests.admin.productsactions;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.WritesData;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.flows.TestOrders;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.DiscountPage;
import uz.aros.autotests.playwrightsupport.AdminApi;
import uz.aros.autotests.playwrightsupport.StorefrontApi;

import java.time.LocalDate;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Цены и акции: документ «Install prices» и акции «Discount» — с созданием документов (дополняет «читающий»
 * {@code ProductsActionsTest}).
 *
 * <p><b>Как не задеть витрину.</b>
 * <ul>
 *   <li>Документ цен создаётся с НОВЫМИ ценами, равными текущим, и НЕ проводится («Post» меняет цены для всех);
 *       после теста документ удаляется.</li>
 *   <li>Акции создаются только для тестового склада «QA-Warehouse-A» (покупатели его не видят) и после теста
 *       отменяются и удаляются. Товар — дешёвый вариант из магазина тестового покупателя.</li>
 * </ul>
 */
@Epic("Admin panel")
@Feature("Действия с товарами")
@Tag("admin-products-actions")
@WritesData
public class PricingCrudTest extends AdminUiTest {

    private static final String QA_WAREHOUSE_A = "QA-Warehouse-A";

    // ------------------------------------------------------------------ документ цен

    @Test
    @Tag("PRICE-001")
    @P1
    @DisplayName("PRICE-001 · Документ изменения цен: строка с товаром, старые и новые цены B2B/B2C/B2M сохраняются")
    void installPriceDocumentIsSaved() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        AdminPage admin = new AdminPage(page).open("/products-actions/install-prices/create");
        admin.button("Add").click();
        Locator row = admin.main().locator("tbody tr").last();
        admin.reactSelect(row, "Select product", String.valueOf(variant), "ID: " + variant);
        // Старые цены (колонки B2B, B2C, B2M) подтягиваются с сервера после выбора товара; поля новых цен заполняем
        // только после этого — иначе форма перерисуется и сбросит их в 0. Новая цена = старая цена своего типа:
        // даже если документ кто-то проведёт, цены на витрине не изменятся.
        String[] types = {"b2b", "b2c", "b2m"};
        for (int i = 0; i < 3; i++) {
            int column = 2 + i * 2;
            page.waitForCondition(() -> !row.locator("td").nth(column).innerText().replaceAll("\\D", "").isEmpty(),
                    new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
        }
        page.waitForTimeout(500);
        for (int i = 0; i < 3; i++) {
            String old = row.locator("td").nth(2 + i * 2).innerText().replaceAll("\\D", "");
            Locator input = row.locator("input[name$='new_price_" + types[i] + "']");
            input.fill(old);
            // Поле само форматирует число («5,000»), поэтому сравниваем только цифры.
            page.waitForCondition(() -> input.inputValue().replaceAll("\\D", "").equals(old),
                    new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(5_000));
        }

        com.microsoft.playwright.Response r = admin.submitAndGetResponse("POST", "/v2/install-prices/", () -> admin.button("Save").click());
        Assertions.assertTrue(r.status() == 201 || r.status() == 200, "Документ цен не сохранён: " + r.status() + " " + r.text());
        long id = JsonParser.parseString(r.text()).getAsJsonObject().get("id").getAsLong();
        cleanup("документ цен #" + id, () -> {
            AdminApi.Response d = AdminApi.delete("v2/install-prices/" + id + "/");
            if (!d.ok() && d.status() != 404) throw new IllegalStateException(d.toString());
        });

        JsonObject saved = AdminApi.get("v2/install-prices/" + id + "/").json();
        Assertions.assertTrue(saved.get("posted_date") == null || saved.get("posted_date").isJsonNull(),
                "Сохранённый (не проведённый) документ не должен иметь даты проведения");
        admin.open("/products-actions/install-prices/" + id);
        assertThat(admin.main()).containsText("ID: " + variant);
        assertColumns(admin, java.util.List.of("Old price B2B", "New price B2B", "Old price B2C", "New price B2C", "Old price B2M", "New price B2M"));
    }

    @Test
    @Tag("PRICE-003")
    @P2
    @DisplayName("PRICE-003 · Документ цен с нулевыми новыми ценами не сохраняется")
    void zeroNewPricesAreRejected() {
        guardWrites();
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        AdminPage admin = new AdminPage(page).open("/products-actions/install-prices/create");
        admin.button("Add").click();
        Locator row = admin.main().locator("tbody tr").last();
        admin.reactSelect(row, "Select product", String.valueOf(variant), "ID: " + variant);
        page.waitForCondition(() -> !row.locator("td").nth(2).innerText().replaceAll("\\D", "").isEmpty(),
                new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
        page.waitForTimeout(500);
        for (String type : new String[]{"b2b", "b2c", "b2m"}) {
            row.locator("input[name$='new_price_" + type + "']").fill("0");
        }
        // Поле цены форматирует число при потере фокуса, и первый клик по «Save» уходит только на это.
        // Поэтому сначала уводим фокус клавишей Tab, а уже потом жмём «Save».
        page.keyboard().press("Tab");
        page.waitForTimeout(300);

        Locator error = page.getByText("At least one new price (B2B, B2C, or B2M) must be provided").first();
        for (int attempt = 0; attempt < 3 && !error.isVisible(); attempt++) {
            admin.button("Save").click();
            page.waitForTimeout(1_000);
        }
        assertThat(error).isVisible();
        assertNothingWasSent("Документ цен с нулевыми ценами");
    }

    // ------------------------------------------------------------------ акции

    /** Акция на тестовом складе со скидкой 10% на дешёвый товар; регистрирует отмену и удаление. */
    private long createDiscount(DiscountPage discount, String title, LocalDate from, LocalDate to, long variant) {
        discount.openCreate().choosePeriod(from, to).chooseOnlyWarehouse(QA_WAREHOUSE_A).fillTitles(title).addProduct(variant);
        Locator row = discount.lastRow();
        discount.setDiscountFactor(row, 0.9);
        assertThat(row.locator("td").nth(7)).containsText("10");

        com.microsoft.playwright.Response r = discount.submitAndGetResponse("POST", "/products/discounts/", () -> discount.button("Save").click());
        Assertions.assertTrue(r.status() == 201 || r.status() == 200, "Акция не создана: " + r.status() + " " + r.text());
        // Сервер отвечает только «Discount created successfully», без id — находим акцию по уникальному названию.
        long id = AdminApi.get("products/discounts/?page_size=20&search=" + AdminApi.q(title)).results().stream()
                .filter(d -> title.equals(d.get("title_en").getAsString())).findFirst()
                .orElseThrow(() -> new AssertionError("Созданная акция «" + title + "» не нашлась в списке")).get("id").getAsLong();
        cleanup("акция «" + title + "» #" + id, () -> {
            // Удалить можно только отменённую акцию: сначала отмена, потом удаление.
            String status = AdminApi.get("products/discounts/" + id + "/").json().get("status").getAsString();
            if (!status.equals("cancelled") && !status.equals("expired")) {
                AdminApi.Response c = AdminApi.post("products/discounts/" + id + "/cancel/", Map.of());
                if (!c.ok()) throw new IllegalStateException("отмена: " + c);
            }
            AdminApi.Response d = AdminApi.delete("products/discounts/" + id + "/");
            if (!d.ok() && d.status() != 404) throw new IllegalStateException("удаление: " + d);
        });
        return id;
    }

    private static String discountStatus(long id) {
        return AdminApi.get("products/discounts/" + id + "/").json().get("status").getAsString();
    }

    @Test
    @Tag("DISC-001")
    @Tag("DISC-003")
    @P1
    @DisplayName("DISC-001/003 · Акция на тестовом складе: создаётся, % считается по каждому типу цены, будущие даты → «Upcoming»")
    void createUpcomingDiscount() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        String title = autotestName("discount");
        DiscountPage discount = new DiscountPage(page);
        long id = createDiscount(discount, title, LocalDate.now().plusDays(2), LocalDate.now().plusDays(9), variant);

        Assertions.assertEquals("upcoming", discountStatus(id), "Акция с будущими датами должна быть «Upcoming»");
        discount.openDiscount(id);
        Locator row = discount.lastRow();
        for (int type = 0; type < 3; type++) {
            Assertions.assertTrue(discount.percent(row, type).contains("10"),
                    "Процент скидки по типу цены #" + type + " должен быть ≈10%: «" + discount.percent(row, type) + "»");
        }
        discount.open("/products-actions/discount?status=upcoming&page_size=50");
        discount.table().waitForRows();
        // Название в списке обрезается многоточием — строку ищем по номеру акции в первой колонке.
        Locator listRow = discount.main().locator("tbody tr").filter(new Locator.FilterOptions().setHas(
                page.locator("td:first-child", new com.microsoft.playwright.Page.LocatorOptions()
                        .setHasText(java.util.regex.Pattern.compile("^" + id + "$"))))).first();
        assertThat(listRow).containsText("Upcoming");
        assertThat(listRow).containsText(QA_WAREHOUSE_A);
    }

    @Test
    @Tag("DISC-002")
    @P1
    @DisplayName("DISC-002 · Скидочная цена выше текущей не сохраняется, равная текущей — допускается")
    void discountPriceAboveCurrentIsRejected() {
        guardWrites();
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        DiscountPage discount = new DiscountPage(page).openCreate();
        discount.choosePeriod(LocalDate.now().plusDays(2), LocalDate.now().plusDays(3))
                .chooseOnlyWarehouse(QA_WAREHOUSE_A).fillTitles(autotestName("discount")).addProduct(variant);
        Locator row = discount.lastRow();

        discount.setDiscountDelta(row, 1_000);
        discount.button("Save").click();
        page.waitForTimeout(1_500);
        assertNothingWasSent("Акция со скидочной ценой выше текущей");

        discount.setDiscountDelta(row, 0);
        discount.button("Save").click();
        page.waitForCondition(() -> !attemptedWrites.isEmpty(), new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(10_000));
        Assertions.assertTrue(attemptedWrites.get(0).contains("/products/discounts/"),
                "Скидочная цена, равная текущей, должна допускаться (форма должна отправить акцию): " + attemptedWrites);
    }

    @Test
    @Tag("DISC-003")
    @P1
    @DisplayName("DISC-003 · Статусы по датам: акция с сегодняшнего дня — «Active», прошедшие дни выбрать нельзя")
    void activeDiscountAndPastDatesDisabled() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        DiscountPage discount = new DiscountPage(page);
        long id = createDiscount(discount, autotestName("discount"), LocalDate.now(), LocalDate.now().plusDays(1), variant);

        long deadline = System.currentTimeMillis() + 60_000;
        while (!discountStatus(id).equals("active") && System.currentTimeMillis() < deadline) {
            page.waitForTimeout(3_000);
        }
        Assertions.assertEquals("active", discountStatus(id), "Акция, начавшаяся сегодня, должна стать «Active»");

        discount.openCreate().periodButton().click();
        LocalDate yesterday = LocalDate.now().minusDays(1);
        // Календарь открывается на текущем месяце. Если «вчера» — в прошлом месяце (сегодня 1-е число), листаем назад.
        if (yesterday.getMonthValue() != LocalDate.now().getMonthValue()) {
            page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                    new com.microsoft.playwright.Page.GetByRoleOptions().setName("Go to previous month")).click();
        }
        assertThat(discount.day(yesterday)).isDisabled();
    }

    @Test
    @Tag("DISC-004")
    @P2
    @DisplayName("DISC-004 · «Upcoming» можно изменить и отменить; отменённая акция — только просмотр")
    void editAndCancelUpcomingDiscount() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        DiscountPage discount = new DiscountPage(page);
        long id = createDiscount(discount, autotestName("discount"), LocalDate.now().plusDays(3), LocalDate.now().plusDays(5), variant);

        discount.openDiscount(id);
        // Форма акции заполняется данными с сервера уже после появления таблицы: ждём, пока в поле названия
        // окажется текущее название, иначе наш ввод будет перезаписан загрузкой.
        assertThat(discount.main().getByPlaceholder("Title en")).not().hasValue("");
        String renamed = autotestName("discount edited");
        discount.fillTitles(renamed);
        assertThat(discount.button("Save")).isEnabled();
        page.keyboard().press("Tab"); // первый клик по «Save» иначе уйдёт только на снятие фокуса с поля
        Assertions.assertEquals(200, discount.submitAndWait("PATCH", "/products/discounts/" + id + "/", () -> discount.button("Save").click()));
        Assertions.assertEquals(renamed, AdminApi.get("products/discounts/" + id + "/").json().get("title_en").getAsString());

        discount.openDiscount(id);
        discount.button("Cancel promotion").click();
        Locator confirm = page.getByRole(com.microsoft.playwright.options.AriaRole.DIALOG)
                .filter(new Locator.FilterOptions().setHasText("Cancel this promotion?"));
        assertThat(confirm).containsText("can no longer be edited");
        int status = discount.submitAndWait("POST", "/cancel/", () -> confirm.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Cancel promotion").setExact(true)).click());
        Assertions.assertTrue(status == 200 || status == 201, "Отмена акции: HTTP " + status);
        Assertions.assertEquals("cancelled", discountStatus(id));

        discount.openDiscount(id);
        assertTextsPresent(discount, "Cancelled");
        // У отменённой акции сохранять и отменять нечего: кнопок нет либо они неактивны.
        for (String name : new String[]{"Save", "Add", "Cancel promotion"}) {
            Locator button = discount.button(name);
            Assertions.assertTrue(button.count() == 0 || button.isDisabled(),
                    "У отменённой акции кнопка «" + name + "» должна быть недоступна");
        }
    }

    @Test
    @Tag("DISC-006")
    @P2
    @DisplayName("DISC-006 · Акция на одном складе не действует в магазине другого склада")
    void discountOnlyOnSelectedWarehouse() {
        long variant = TestOrders.cheapVariantInBuyerStore(1);
        double priceBefore = storefrontPrice(variant);
        DiscountPage discount = new DiscountPage(page);
        long id = createDiscount(discount, autotestName("discount"), LocalDate.now(), LocalDate.now().plusDays(1), variant);
        long deadline = System.currentTimeMillis() + 60_000;
        while (!discountStatus(id).equals("active") && System.currentTimeMillis() < deadline) {
            page.waitForTimeout(3_000);
        }

        // Тестовый покупатель привязан к другому магазину — для него цена товара не должна измениться.
        Assertions.assertEquals(priceBefore, storefrontPrice(variant), 0.01,
                "Акция склада " + QA_WAREHOUSE_A + " не должна менять цену в магазине покупателя");
    }

    /** Цена варианта для тестового покупателя (как её показывает витрина). */
    private static double storefrontPrice(long variant) {
        for (JsonObject v : StorefrontApi.get("products/product-variants/?page_size=150&ordering=price").results()) {
            if (v.get("id").getAsLong() == variant) return v.get("price").getAsDouble();
        }
        throw new AssertionError("Вариант " + variant + " не найден в выдаче витрины");
    }
}
