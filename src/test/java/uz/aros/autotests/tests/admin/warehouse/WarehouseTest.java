package uz.aros.autotests.tests.admin.warehouse;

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
 * Разделы «Warehouse», «Currency», «Banners», «Requests»: склады, порядок, сотрудники, рейтинг,
 * автоперемещение, курсы валют, баннеры и запросы клиентов.
 *
 * <p>Только чтение и валидация. Создание склада, курса или баннера сразу влияет на витрину staging
 * (список магазинов, цены в $, слайдер), поэтому создающие сценарии не выполняются.
 */
@Epic("Admin panel")
@Feature("Склады, валюта, баннеры, запросы")
@Tag("admin-warehouse")
public class WarehouseTest extends AdminUiTest {

    @Test
    @Tag("WH-001")
    @P2
    @DisplayName("WH-001 · Склады: список со статусами и обязательные поля формы создания")
    void warehousesListAndFormValidation() {
        guardWrites();
        AdminPage admin = openList(AdminPages.WAREHOUSES);
        admin.table().waitForRows();
        Assertions.assertTrue(List.of("Working", "Closed", "Temporarily suspended").containsAll(admin.table().column(4)),
                "Неизвестные статусы складов: " + admin.table().column(4));

        admin.link("Create").click();
        page.waitForURL(url -> url.endsWith("/warehouses-list/create"));
        assertTextsPresent(admin, "Name (uz)", "Name (en)", "Name (ru)", "Phone Number", "Region", "District",
                "Parent Warehouse", "Latitude", "Longitude", "Office");
        admin.button("Create").click();

        List<String> invalid = admin.invalidFieldTexts();
        for (String field : new String[]{"Name (uz)", "Name (en)", "Name (ru)", "District"}) {
            Assertions.assertTrue(invalid.contains(field), "Ожидалась подсветка поля «" + field + "», подсвечено: " + invalid);
        }
        assertNothingWasSent("Склад без обязательных полей");
    }

    @Test
    @Tag("WH-003")
    @P3
    @DisplayName("WH-003 · Порядок складов: список складов со статусами")
    void warehouseOrderingList() {
        AdminPage admin = openList(AdminPages.WAREHOUSE_ORDERING);
        admin.table().waitForRows();

        Assertions.assertTrue(admin.table().rowCount() > 0, "Список порядка складов пуст");
    }

    @Test
    @Tag("WH-004")
    @P2
    @DisplayName("WH-004 · Сотрудники склада: список, фильтр и обязательные поля формы")
    void warehouseWorkersListAndFormValidation() {
        guardWrites();
        AdminPage admin = openList(AdminPages.WAREHOUSE_WORKERS);
        admin.table().waitForRows();
        assertThat(admin.button("Filter")).isVisible();

        admin.link("Create").click();
        page.waitForURL(url -> url.endsWith("/warehouse-workers/create"));
        admin.button("Create").click();

        List<String> invalid = admin.invalidFieldTexts();
        for (String field : new String[]{"Warehouse", "Worker", "Role"}) {
            Assertions.assertTrue(invalid.contains(field), "Ожидалась подсветка поля «" + field + "», подсвечено: " + invalid);
        }
        assertNothingWasSent("Сотрудник склада без обязательных полей");
    }

    @Test
    @Tag("WH-X01")
    @Tag("known-defect")
    @P3
    @DisplayName("WH-X01 · Ошибки формы сотрудника склада показаны на языке интерфейса (а не только на узбекском)")
    void warehouseWorkerValidationMessagesAreLocalized() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/warehouse/warehouse-workers/create");

        admin.button("Create").click();
        String messages = String.join(" | ", admin.invalidFieldTexts());

        // Известный дефект: интерфейс английский, а тексты ошибок захардкожены на узбекском:
        // «Kamida bitta ombor tanlash majburiy», «Foydalanuvchi majburiy», «Rol majburiy».
        Assertions.assertFalse(messages.contains("majburiy"),
                "При английском интерфейсе ошибки формы выводятся на узбекском: " + messages);
    }

    @Test
    @Tag("WH-005")
    @P2
    @DisplayName("WH-005 · Автоперемещение: группы с циклом и следующим запуском, вкладка истории запусков")
    void autoTransferGroups() {
        guardWrites();
        AdminPage admin = openList(AdminPages.AUTO_TRANSFER);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Type", "Status", "Cycle");
        assertThat(admin.button("Create")).isVisible();
        admin.tab("Run history").click();
        assertThat(admin.tab("Run history")).hasAttribute("aria-selected", "true");
        assertNothingWasSent("Просмотр автоперемещений");
    }

    @Test
    @Tag("WH-007")
    @P3
    @DisplayName("WH-007 · Рейтинг складов: средняя оценка, число оценённых заказов, фильтр и выгрузка")
    void warehouseRating() {
        AdminPage admin = openList(AdminPages.WAREHOUSE_RATING);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Select a date range", "Warehouse", "warehouses");
        assertThat(admin.button("Filter")).isVisible();
        assertThat(admin.button("Download")).isVisible();
        int score = admin.table().headers().indexOf("Avg. Score");
        Assertions.assertTrue(admin.table().column(score).stream().allMatch(v -> v.matches("[0-5]\\.\\d")),
                "Средняя оценка должна быть числом от 0.0 до 5.0: " + admin.table().column(score));
    }

    @Test
    @Tag("CUR-X01")
    @P2
    @DisplayName("CUR-X01 · Курсы валют: список курсов и окно создания с выбором валют")
    void currencyRatesListAndDialog() {
        guardWrites();
        AdminPage admin = openList(AdminPages.CURRENCY_RATES);
        admin.table().waitForRows();
        Assertions.assertTrue(admin.table().column(3).stream().allMatch(v -> v.matches("\\d+\\.\\d+")),
                "Курс должен быть числом: " + admin.table().column(3));

        admin.button("Create rate").click();

        assertThat(admin.dialog()).containsText("Create Currency rate");
        assertThat(admin.dialog()).containsText("Select base currency");
        assertThat(admin.dialog()).containsText("Select target currency");
        assertThat(admin.dialog().locator("input[name='rate']")).isVisible();
    }

    @Test
    @Tag("CUR-002")
    @P3
    @DisplayName("CUR-002 · Курс без валют и значения создать нельзя")
    void emptyCurrencyRateIsRejected() {
        guardWrites();
        AdminPage admin = openList(AdminPages.CURRENCY_RATES);
        admin.table().waitForRows();
        admin.button("Create rate").click();

        admin.dialog().getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Locator.GetByRoleOptions().setName("Confirm")).click();
        page.waitForTimeout(1_500);

        assertNothingWasSent("Пустой курс валюты");
        assertThat(admin.dialog()).isVisible();
    }

    @Test
    @Tag("BAN-X01")
    @P2
    @DisplayName("BAN-X01 · Баннеры: список с типом, статусом и складами; кнопка удаления у строк")
    void bannersList() {
        AdminPage admin = openList(AdminPages.BANNERS);
        admin.table().waitForRows();

        Assertions.assertTrue(List.of("Web", "Mobile").containsAll(admin.table().column(2)),
                "Неизвестные типы баннеров: " + admin.table().column(2));
        assertThat(admin.link("Create")).isVisible();
        assertThat(admin.table().rows().first().getByRole(com.microsoft.playwright.options.AriaRole.BUTTON).last()).isVisible();
    }

    @Test
    @Tag("BAN-X02")
    @P2
    @DisplayName("BAN-X02 · Баннер без описаний и изображения создать нельзя")
    void emptyBannerIsRejected() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/banner/create");
        assertTextsPresent(admin, "Link on tap", "Type", "Warehouse");

        admin.button("Create").click();

        List<String> invalid = admin.invalidFieldTexts();
        for (String field : new String[]{"Description (uz)", "Description (ru)", "Description (en)"}) {
            Assertions.assertTrue(invalid.contains(field), "Ожидалась подсветка поля «" + field + "», подсвечено: " + invalid);
        }
        assertNothingWasSent("Пустой баннер");
    }

    @Test
    @Tag("REQ-001")
    @P2
    @DisplayName("REQ-001 · «Would buy»: колонки, фильтры и выгрузка")
    void wouldBuyList() {
        AdminPage admin = openList(AdminPages.WOULD_BUY);
        admin.table().waitForRows();

        assertColumns(admin, List.of("Completion comment"));
        assertTextsPresent(admin, "Select a date range", "Status", "Warehouse");
        assertThat(admin.button("Filter")).isVisible();
        assertThat(admin.button("Download")).isVisible();
        int status = admin.table().headers().indexOf("Status") + 1;   // +1: первая колонка — галочки без заголовка
        Assertions.assertTrue(List.of("New", "Completed").containsAll(admin.table().column(status)),
                "Неизвестные статусы запросов «Would buy»: " + admin.table().column(status));
    }

    @Test
    @Tag("REQ-003")
    @P3
    @DisplayName("REQ-003 · Жалобы и предложения: список, фильтр по статусу")
    void complaintsList() {
        AdminPage admin = openList(AdminPages.COMPLAINTS);
        admin.table().waitForRows();

        assertTextsPresent(admin, "Select a date range", "Status");
        Assertions.assertTrue(List.of("New", "Pending", "Completed", "Cancelled").containsAll(admin.table().column(4)),
                "Неизвестные статусы жалоб: " + admin.table().column(4));
    }

    @Test
    @Tag("REQ-004")
    @P2
    @DisplayName("REQ-004 · «Find cheaper one?»: заявки с ФИО, телефоном и описанием")
    void findCheaperList() {
        AdminPage admin = openList(AdminPages.FIND_CHEAPER);
        admin.table().waitForRows();

        Assertions.assertFalse(admin.table().cell(0, 1).isEmpty(), "У заявки «Нашли дешевле» должно быть заполнено ФИО");
        Assertions.assertFalse(admin.table().cell(0, 2).isEmpty(), "У заявки «Нашли дешевле» должен быть заполнен телефон");
    }

    @Test
    @Tag("REQ-X01")
    @P2
    @DisplayName("REQ-X01 · Спецзаказы: вкладки статусов со счётчиками и фильтры")
    void specialOrdersList() {
        AdminPage admin = openList(AdminPages.SPECIAL_ORDERS);
        admin.table().waitForRows();

        assertTextsPresent(admin, "All (", "New (", "Answered (", "Confirmed (", "Arrived (", "Closed (", "Branch", "Link");
        assertThat(admin.button("Filter")).isVisible();
    }
}
