package uz.aros.autotests.tests.admin.productsactions;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.base.AdminUiTest;
import uz.aros.autotests.pages.admin.AdminPage;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Товарные документы с проведением: приход (PINC), инвентаризация (INV), перемещения (TRF), касса (BIL).
 *
 * <p><b>Почему почти всё выключено.</b> Задача разрешала такие сценарии только на тестовом складе/товаре без влияния на
 * реальные остатки. На staging 30.11.2026 это не выполняется:
 * <ul>
 *   <li><b>Приход</b> всегда оформляется на основной склад «Main store» (поле склада в форме не выбирается), а проведение
 *       пересчитывает среднюю себестоимость товара для всей компании;</li>
 *   <li><b>Инвентаризация</b> замораживает склад; на обоих тестовых складах («QA-Warehouse-A/B») есть открытые документы
 *       других тестировщиков (заказы, перемещения, окно продаж), а в системе уже висят незавершённые инвентаризации —
 *       запуск сломал бы чужие проверки;</li>
 *   <li><b>Перемещения</b> требуют остатка на складе-отправителе; известного остатка на тестовых складах нет, а отправка
 *       и приёмка переносят реальные остатки;</li>
 *   <li><b>Касса</b>: созданную кассу удалить нельзя, документы кассы двигают деньги.</li>
 * </ul>
 * Автоматизировано то, что не меняет данные: окно незавершённых документов перед запуском инвентаризации (INV-004).
 * Как только появится отдельный тестовый склад без чужих документов и с тестовым товаром — снимите {@code @Disabled}.
 */
@Epic("Admin panel")
@Feature("Действия с товарами")
@Tag("admin-products-actions")
public class StockDocumentsTest extends AdminUiTest {

    private static final String PINC = "Приход всегда на основной склад «Main store» (склад в форме не выбирается), "
            + "проведение меняет реальные остатки и среднюю себестоимость";
    private static final String INV = "Инвентаризация замораживает склад; на QA-Warehouse-A/B открыты документы других "
            + "тестировщиков — запуск помешал бы их проверкам (окно открытых документов проверяет INV-004)";
    private static final String TRF = "Нет тестового склада с известным остатком: перемещение резервирует, отправляет и "
            + "принимает реальные остатки";
    private static final String BIL = "Созданную кассу удалить нельзя, документы кассы двигают деньги";

    @Test
    @Tag("INV-004")
    @P2
    @DisplayName("INV-004 · Перед запуском инвентаризации показывается окно незавершённых документов склада")
    void openDocumentsWindowBeforeInventoryStart() {
        guardWrites();
        AdminPage admin = new AdminPage(page).open("/products-actions/inventory/create");
        admin.reactSelect(admin.main(), "Select warehouse", "QA-Warehouse-A", "QA-Warehouse-A");
        admin.main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start").setExact(true)).first().click();

        Locator window = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Incomplete tasks"));
        assertThat(window).isVisible();
        assertThat(window).containsText("Document");
        assertThat(window).containsText("QA-Warehouse-A");
        assertThat(window.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Continue"))).isVisible();
        window.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel").setExact(true)).click();
        assertThat(window).isHidden();
        assertNothingWasSent("Окно незавершённых документов (инвентаризация не запускалась)");
    }

    // ------------------------------------------------------------------ приход

    @Test @Tag("PINC-002") @P1 @Disabled(PINC) @DisplayName("PINC-002 · Создание документа прихода") void pinc002() { }

    @Test @Tag("PINC-003") @P1 @Disabled(PINC) @DisplayName("PINC-003 · Расчёт средней цены и наценки") void pinc003() { }

    @Test @Tag("PINC-004") @P1 @Disabled(PINC) @DisplayName("PINC-004 · Цена продажи вне допустимого диапазона") void pinc004() { }

    @Test @Tag("PINC-005") @P2 @Disabled(PINC) @DisplayName("PINC-005 · Импорт строк из Excel поставщика") void pinc005() { }

    @Test @Tag("PINC-006") @P2 @Disabled(PINC) @DisplayName("PINC-006 · Импорт Excel с ошибками") void pinc006() { }

    @Test @Tag("PINC-007") @P1 @Disabled(PINC) @DisplayName("PINC-007 · «В пути» → «Получен» → «Post»") void pinc007() { }

    @Test @Tag("PINC-008") @P2 @Disabled(PINC) @DisplayName("PINC-008 · Post недоступен до получения") void pinc008() { }

    @Test @Tag("PINC-009") @P2 @Disabled(PINC) @DisplayName("PINC-009 · Частичное поступление") void pinc009() { }

    @Test @Tag("PINC-010") @P3 @Disabled(PINC) @DisplayName("PINC-010 · Печать этикеток") void pinc010() { }

    @Test @Tag("PINC-011") @P2 @Disabled(PINC) @DisplayName("PINC-011 · Приход закрывает запросы «Would buy»") void pinc011() { }

    // ------------------------------------------------------------------ инвентаризация

    @Test @Tag("INV-001") @P1 @Disabled(INV) @DisplayName("INV-001 · Запуск инвентаризации") void inv001() { }

    @Test @Tag("INV-002") @P1 @Disabled(INV) @DisplayName("INV-002 · Вторая инвентаризация на том же складе") void inv002() { }

    @Test @Tag("INV-003") @P1 @Disabled(INV) @DisplayName("INV-003 · Операции на складе во время инвентаризации") void inv003() { }

    @Test @Tag("INV-005") @P1 @Disabled(INV) @DisplayName("INV-005 · Скачивание и загрузка Excel") void inv005() { }

    @Test @Tag("INV-006") @P2 @Disabled(INV) @DisplayName("INV-006 · Загрузка некорректного файла") void inv006() { }

    @Test @Tag("INV-007") @P2 @Disabled(INV) @DisplayName("INV-007 · Online-инвентаризация: пустые строки пропускаются") void inv007() { }

    @Test @Tag("INV-008") @P1 @Disabled(INV) @DisplayName("INV-008 · Проведение инвентаризации") void inv008() { }

    // ------------------------------------------------------------------ перемещения (TRF-006 — нужен второй аккаунт)

    @Test @Tag("TRF-002") @P1 @Disabled(TRF) @DisplayName("TRF-002 · Создание перемещения") void trf002() { }

    @Test @Tag("TRF-003") @P1 @Disabled(TRF) @DisplayName("TRF-003 · Отправка и приёмка") void trf003() { }

    @Test @Tag("TRF-004") @P2 @Disabled(TRF) @DisplayName("TRF-004 · Возврат перемещения и повторная отправка") void trf004() { }

    @Test @Tag("TRF-005") @P1 @Disabled(TRF) @DisplayName("TRF-005 · Отмена перемещения") void trf005() { }

    @Test @Tag("TRF-007") @P1 @Disabled(TRF) @DisplayName("TRF-007 · Запрос товара (Request)") void trf007() { }

    @Test @Tag("TRF-008") @P2 @Disabled(TRF) @DisplayName("TRF-008 · Отклонение от запрошенного количества требует причину") void trf008() { }

    @Test @Tag("TRF-009") @P3 @Disabled(TRF) @DisplayName("TRF-009 · Уведомления о перемещениях") void trf009() { }

    @Test @Tag("TRF-010") @P3 @Disabled(TRF) @DisplayName("TRF-010 · Печать документа перемещения") void trf010() { }

    // ------------------------------------------------------------------ касса

    @Test @Tag("BIL-001") @P2 @Disabled(BIL) @DisplayName("BIL-001 · Создание кассы") void bil001() { }

    @Test @Tag("BIL-002") @P1 @Disabled(BIL) @DisplayName("BIL-002 · Жизненный цикл документа кассы") void bil002() { }

    @Test @Tag("BIL-003") @P2 @Disabled(BIL) @DisplayName("BIL-003 · Закрытие без сумм продавца") void bil003() { }

    @Test @Tag("BIL-004") @P3 @Disabled(BIL) @DisplayName("BIL-004 · Курс доллара в документе") void bil004() { }
}
