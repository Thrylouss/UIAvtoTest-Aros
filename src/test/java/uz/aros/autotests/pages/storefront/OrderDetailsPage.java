package uz.aros.autotests.pages.storefront;

import com.microsoft.playwright.Page;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;
import uz.aros.autotests.config.EnvConfig;

/**
 * Страница одного заказа в профиле покупателя на витрине — {@code /profile/orders/{id}}.
 *
 * <p>Нужна сквозным тестам админки: «админ сменил статус — что увидел клиент». Блоки страницы подписаны
 * заголовками капсом («СТАТУС», «ОПЛАТА»), а значения идут следующей строкой видимого текста
 * («СТАТУС» → «Отменен», «Статус оплаты» → «Возвращено»), поэтому читаем значение «строка после подписи» —
 * так же, как это делает {@link CheckoutPage}.
 */
public class OrderDetailsPage extends BasePage {

    public OrderDetailsPage(Page page) {
        super(page);
    }

    @Step("Открыть на витрине заказ #{orderId}")
    public OrderDetailsPage open(long orderId) {
        page.navigate(EnvConfig.baseUrl() + "/profile/orders/" + orderId);
        page.getByText("Номер заказа #" + orderId).first().waitFor(new com.microsoft.playwright.Locator.WaitForOptions().setTimeout(20_000));
        return this;
    }

    /** Первая непустая строка видимого текста после строки {@code label} (без учёта регистра); пусто — подписи нет. */
    public String valueAfter(String label) {
        String[] lines = page.locator("body").innerText().split("\\R");
        for (int i = 0; i < lines.length - 1; i++) {
            if (lines[i].trim().equalsIgnoreCase(label)) {
                for (int j = i + 1; j < lines.length; j++) {
                    if (!lines[j].isBlank()) {
                        return lines[j].trim();
                    }
                }
            }
        }
        return "";
    }

    /** Статус заказа: «Создан», «Отменен», …  (блок «СТАТУС»). */
    public String status() {
        return valueAfter("Статус");
    }

    public String paymentStatus() {
        return valueAfter("Статус оплаты");
    }

    public String cancelReason() {
        return valueAfter("Причина отмены");
    }

    public String paymentMethod() {
        return valueAfter("Способ оплаты");
    }

    /** Перечитать страницу (статус на витрине обновляется только при новой загрузке). */
    public OrderDetailsPage reload(long orderId) {
        return open(orderId);
    }
}
