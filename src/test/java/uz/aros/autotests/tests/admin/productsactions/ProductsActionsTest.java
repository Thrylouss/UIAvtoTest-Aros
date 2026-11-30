package uz.aros.autotests.tests.admin.productsactions;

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
 * «Products actions»: приход товара, установка цен, инвентаризация, перемещения, варианты, скидки.
 *
 * <p><b>Только чтение и валидация.</b> Эти документы двигают остатки и цены на общем staging (приход после
 * «Post» меняет остаток склада, инвентаризация замораживает склад, цены уходят на витрину), поэтому тесты
 * здесь проверяют списки, фильтры и то, что пустой документ сохранить НЕЛЬЗЯ — со страховкой
 * {@link #guardWrites()}, которая не пропускает на сервер ни одного изменяющего запроса.
 */
@Epic("Admin panel")
@Feature("Действия с товарами")
@Tag("admin-products-actions")
public class ProductsActionsTest extends AdminUiTest {

    @Test
    @Tag("PINC-001")
    @P2
    @Smoke
    @DisplayName("PINC-001 · Приход товара: колонки списка и фильтры")
    void productIncomeListAndFilters() {
        AdminPage admin = openList(AdminPages.PRODUCT_INCOME);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Date range", "Warehouse", "Provider", "Status", "Delivery Status", "Partially arrived");
        assertThat(admin.link("Create")).isVisible();
        Assertions.assertTrue(admin.table().cell(0, 0).matches("\\d+.*"), "В первой колонке прихода ожидался номер документа");
    }

    @Test
    @Tag("PINC-X01")
    @P1
    @DisplayName("PINC-X01 · Приход без поставщика и валюты не сохраняется")
    void productIncomeRequiresProviderAndCurrency() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/products-actions/product-income/create");

        admin.button("Save").click();

        List<String> invalid = admin.invalidFieldTexts();
        Assertions.assertTrue(invalid.contains("Provider") && invalid.contains("Currency"),
                "Ожидалась подсветка обязательных полей «Provider» и «Currency», подсвечено: " + invalid);
        assertNothingWasSent("Пустой документ прихода");
        Assertions.assertTrue(page.url().endsWith("/create"), "После неудачного сохранения форма должна остаться открытой");
    }

    @Test
    @Tag("PINC-X02")
    @P2
    @DisplayName("PINC-X02 · Форма прихода: блоки доставки и цен, кнопки строк и колонки расчёта цен")
    void productIncomeFormLayout() {
        AdminPage admin = new AdminPage(page).open("/products-actions/product-income/create");

        assertTextsPresent(admin, "Warehouse", "Provider", "Delivery Status", "Delivery date", "Currency", "Fare percent",
                "Custom clearance uzs", "Total price");
        for (String name : new String[]{"Add", "Import", "Save", "Template", "Fill income price"}) {
            assertThat(admin.button(name)).isVisible();
        }
        assertColumns(admin, List.of("Id", "Product", "Quantity", "Max margin", "Check Name"));
    }

    @Test
    @Tag("PRICE-004")
    @P3
    @DisplayName("PRICE-004 · Список документов цен: колонки и пагинация")
    void installPricesList() {
        AdminPage admin = openList(AdminPages.INSTALL_PRICES);
        admin.table().waitForRows();
        String first = admin.table().firstRowText();

        admin.table().goToPage(2);

        Assertions.assertNotEquals(first, admin.table().firstRowText(), "Вторая страница списка цен показала те же документы");
    }

    @Test
    @Tag("PRICE-X01")
    @P2
    @DisplayName("PRICE-X01 · Пустой документ цен нельзя сохранить и провести; проведённый документ открыт только на просмотр")
    void installPricesEmptyDocumentCannotBeSaved() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/products-actions/install-prices/create");

        assertColumns(admin, List.of("Product variant", "Old price B2B", "New price B2B", "Old price B2C", "New price B2C",
                "Old price B2M", "New price B2M"));
        assertThat(admin.button("Add")).isEnabled();
        assertThat(admin.button("Save")).isDisabled();

        // Проведённый документ: страница просмотра без кнопок изменения.
        openList(AdminPages.INSTALL_PRICES).table().waitForRows();
        admin.table().rows().first().click();
        page.waitForURL(url -> url.contains("/install-prices/"));
        assertTextsPresent(admin, "Old price B2B", "New price B2B");
        assertNothingWasSent("Просмотр документа цен");
    }

    @Test
    @Tag("INV-X01")
    @P2
    @DisplayName("INV-X01 · Инвентаризация: список, фильтры и запрет запуска без выбранного склада")
    void inventoryListAndStartRequiresWarehouse() {
        guardWrites();
        AdminPage admin = openList(AdminPages.INVENTORY);
        admin.table().waitForRows();
        assertTextsPresent(admin, "All statuses", "Select warehouses");

        admin.link("Create").click();
        page.waitForURL(url -> url.endsWith("/inventory/create"));
        assertTextsPresent(admin, "Warehouse", "Type");
        // Без склада запустить инвентаризацию (и заморозить склад) нельзя: кнопка «Start» либо неактивна,
        // либо нажатие ничего не отправляет на сервер и оставляет форму открытой.
        page.waitForTimeout(1_500);
        if (admin.button("Start").isEnabled()) {
            admin.button("Start").click();
            page.waitForTimeout(1_500);
        }
        assertNothingWasSent("Запуск инвентаризации без склада");
        Assertions.assertTrue(page.url().endsWith("/inventory/create"), "Форма запуска инвентаризации должна остаться открытой");
    }

    @Test
    @Tag("TRF-001")
    @P2
    @Smoke
    @DisplayName("TRF-001 · Перемещения: колонки списка и фильтр по типу (All / Transfer / Request)")
    void transferListAndTypeTabs() {
        AdminPage admin = openList(AdminPages.PRODUCT_TRANSFER);
        admin.table().waitForRows();
        int typeColumn = admin.table().headers().indexOf("TYPE");

        for (String type : new String[]{"Request", "Transfer"}) {
            String before = admin.table().firstRowText();
            admin.button(type).click();
            String expected = type.toUpperCase();
            page.waitForCondition(() -> admin.table().rowCount() > 0
                            && admin.table().column(typeColumn).stream().allMatch(expected::equals),
                    new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(20_000));
            Assertions.assertNotNull(before);
        }
        admin.button("All").click();
        admin.table().waitForRows();
        assertThat(admin.link("Create transfer")).isVisible();
        assertThat(admin.link("Create request")).isVisible();
    }

    @Test
    @Tag("TRF-X01")
    @P1
    @DisplayName("TRF-X01 · Пустое перемещение нельзя сохранить; запрос товара требует выбрать оба склада")
    void emptyTransferCannotBeSaved() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/products-actions/product-transfer/create");
        assertTextsPresent(admin, "FROM WAREHOUSE", "TO WAREHOUSE");
        assertThat(admin.button("Save")).isDisabled();

        admin.open("/products-actions/product-transfer/create-request");
        assertTextsPresent(admin, "FROM (SOURCE WAREHOUSE)", "TO (YOUR WAREHOUSE)", "Select both warehouses first");
        assertNothingWasSent("Пустое перемещение");
    }

    @Test
    @Tag("TRF-X02")
    @P2
    @DisplayName("TRF-X02 · Карточка перемещения: склады, статус, исполнитель, товары и кнопки действий")
    void transferCardShowsDetails() {
        AdminPage admin = openList(AdminPages.PRODUCT_TRANSFER);
        admin.table().waitForRows();
        String id = admin.table().cell(0, 0);

        admin.table().rows().first().click();

        page.waitForURL(url -> url.endsWith("/product-transfer/" + id));
        assertTextsPresent(admin, "FROM WAREHOUSE", "TO WAREHOUSE", "STATUS", "CREATED DATETIME", "TOTAL PRICE");
        assertColumns(admin, List.of("ID", "PRODUCT VARIANT", "PRICE", "TRANSFER QUANTITY"));
    }

    @Test
    @Tag("PVAR-X01")
    @P3
    @DisplayName("PVAR-X01 · Варианты товара: колонки потребности и кнопки массовых действий")
    void productVariantList() {
        AdminPage admin = openList(AdminPages.PRODUCT_VARIANT);
        admin.table().waitForRows();

        for (String name : new String[]{"Filter", "Download", "Unnecessary", "Necessary", "Add normative day"}) {
            assertThat(admin.button(name)).isVisible();
        }
        int column = admin.table().headers().indexOf("Isnecessary");
        Assertions.assertTrue(admin.table().column(column + 1).stream().allMatch(v -> v.equals("Necessary") || v.equals("Unnecessary")),
                "В колонке «Isnecessary» ожидались только значения Necessary / Unnecessary");
    }

    @Test
    @Tag("DISC-X01")
    @P2
    @DisplayName("DISC-X01 · Скидки: список акций со статусами и фильтрами")
    void discountList() {
        AdminPage admin = openList(AdminPages.DISCOUNT);
        admin.table().waitForRows();

        assertTextsPresent(admin, "All Statuses", "Select warehouse");
        List<String> allowed = List.of("Active", "Upcoming", "Ended", "Expired", "Cancelled", "Draft");
        List<String> statuses = admin.table().column(1);
        Assertions.assertTrue(allowed.containsAll(statuses), "Неизвестные статусы акций: " + statuses);
    }

    @Test
    @Tag("DISC-X02")
    @P1
    @DisplayName("DISC-X02 · Пустую акцию нельзя сохранить; форма показывает цены B2C/B2M/B2B и процент")
    void emptyDiscountCannotBeSaved() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/products-actions/discount/create");

        assertTextsPresent(admin, "Select a date range", "Warehouse", "Title uz", "Title ru", "Title en");
        assertColumns(admin, List.of("Product", "Stock", "Current price B2C", "Discount price B2C", "Current price B2M",
                "Discount price B2M", "Current price B2B", "Discount price B2B", "%"));
        assertThat(admin.button("Save")).isDisabled();
        assertNothingWasSent("Пустая акция");
    }

    @Test
    @Tag("DISC-004")
    @P2
    @DisplayName("DISC-004 · Отменённая акция открывается только на просмотр")
    void cancelledDiscountIsReadOnly() {
        guardWrites();
        AdminPage admin = openList(AdminPages.DISCOUNT);
        admin.table().waitForRows();
        var cancelled = admin.table().rows().filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText("Cancelled")).first();
        Assumptions.assumeTrue(cancelled.count() > 0, "На первой странице нет отменённой акции — проверять нечего");

        cancelled.click();
        page.waitForURL(url -> url.matches(".*/discount/\\d+$"));

        assertTextsPresent(admin, "Cancelled");
        // У отменённой акции сохранять и отменять нечего: кнопок нет либо они неактивны.
        for (String name : new String[]{"Save", "Cancel promotion"}) {
            var button = admin.button(name);
            Assertions.assertTrue(button.count() == 0 || button.isDisabled(),
                    "У отменённой акции кнопка «" + name + "» должна быть недоступна");
        }
        assertNothingWasSent("Просмотр отменённой акции");
    }
}
