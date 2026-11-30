package uz.aros.autotests.pages.storefront;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;
import uz.aros.autotests.config.EnvConfig;

/**
 * «Спецзаказ» в профиле покупателя — {@code /profile/sales-window}: сюда попадают документы, которые сотрудник
 * отправил клиенту из «Окна продаж» админки. Вкладки «Запрошенные», «Текущие», «Архив»; у документа — «Показать»,
 * а на странице документа — «Оформить заказ» (подтвердить, создаётся обычный заказ) и «Возврат» (отказаться).
 */
public class SpecialOrdersPage extends BasePage {

    public SpecialOrdersPage(Page page) {
        super(page);
    }

    @Step("Открыть «Спецзаказ» в профиле покупателя")
    public SpecialOrdersPage open() {
        page.navigate(EnvConfig.baseUrl() + "/profile/sales-window");
        page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Текущие")).waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        return this;
    }

    public Locator tab(String name) {
        return page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(name));
    }

    /** Карточка документа «Номер заказа #id» в открытой вкладке. */
    public Locator document(long id) {
        return page.getByText("Номер заказа #" + id, new Page.GetByTextOptions().setExact(true));
    }

    @Step("Открыть документ #{id}")
    public SpecialOrdersPage openDocument(long id) {
        page.navigate(EnvConfig.baseUrl() + "/profile/sales-window/sales-window-detail/" + id);
        confirmButton().waitFor(new Locator.WaitForOptions().setTimeout(20_000));
        // Итоги и стоимость доставки страница досчитывает отдельными запросами; пока они идут, «Оформить заказ»
        // ничего не отправляет. Ждём, пока сеть успокоится.
        page.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE);
        page.waitForTimeout(1_000);
        return this;
    }

    /** «Оформить заказ» — клиент принимает предложение, сайт создаёт обычный заказ. */
    public Locator confirmButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Оформить заказ").setExact(true));
    }

    public Locator declineButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Возврат").setExact(true));
    }
}
