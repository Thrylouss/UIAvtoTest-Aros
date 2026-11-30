package uz.aros.autotests.base;

import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Tag;
import uz.aros.autotests.playwrightsupport.AdminSession;
import uz.aros.autotests.pages.admin.AdminPage;
import uz.aros.autotests.pages.admin.AdminPages;
import uz.aros.autotests.playwrightsupport.PlaywrightManager;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Родитель для ВСЕХ тестов админ-панели (staging-admin.aros.uz).
 *
 * <p><b>1. Тег {@code admin}.</b> JUnit наследует теги от родительского класса, поэтому каждый
 * тест-наследник автоматически получает его, и запуск можно делить по сайтам одним выражением:
 * <pre>
 *   mvn test -Dgroups=admin          — только админка
 *   mvn test -Dgroups='!admin'       — только сайт для клиентов (витрина)
 *   mvn test                         — оба сайта сразу
 * </pre>
 * Telegram-бот делает то же самое словами {@code admin} / {@code site} в команде.
 *
 * <p><b>2. Готовая сессия.</b> Каждый тест стартует УЖЕ вошедшим в админку: вход через форму выполняется
 * один раз за прогон ({@link AdminSession}), а дальше сессия подставляется из файла — так же, как
 * {@link AuthenticatedUiTest} делает для витрины. Тестам самой формы входа сессия не нужна — они
 * переопределяют {@link #authenticated()} и получают страницу «гостя».
 *
 * <p><b>3. Английский интерфейс.</b> Подписи в локаторах админ-тестов — английские (как в Excel с
 * тест-кейсами), поэтому язык админки фиксируется для каждой страницы (см. {@link AdminSession#LANG_INIT_SCRIPT}).
 *
 * <p><b>Правило безопасности для наследников.</b> Staging общий: тесты админки по умолчанию только ЧИТАЮТ.
 * Всё, что тест создаёт, называется с префиксом {@link #AUTOTEST_PREFIX} и удаляется в конце теста;
 * сценарии, которые двигают деньги, долги и остатки, пишутся только на тестовом аккаунте или помечаются
 * {@code @Disabled} с объяснением.
 */
@Tag("admin")
public abstract class AdminUiTest extends BaseUiTest {

    /** Префикс названий всех сущностей, которые создают автотесты, — по нему их легко найти и удалить. */
    public static final String AUTOTEST_PREFIX = "AUTOTEST";

    /** {@code true} (по умолчанию) — тест стартует вошедшим в админку; {@code false} — гостем (тесты входа). */
    protected boolean authenticated() {
        return true;
    }

    @Override
    protected Page createPage() {
        Page newPage = PlaywrightManager.newPage(authenticated() ? AdminSession.adminState() : null, false);
        // Язык выставляется до загрузки любой страницы админки (и для гостя, и для вошедшего).
        newPage.context().addInitScript(AdminSession.LANG_INIT_SCRIPT);
        return newPage;
    }

    // ------------------------------------------------------------------ страховка от записи на staging

    /** Изменяющие запросы (POST/PUT/PATCH/DELETE), которые страница ПЫТАЛАСЬ отправить после {@link #guardWrites()}. */
    protected final List<String> attemptedWrites = new CopyOnWriteArrayList<>();

    /**
     * Включает «режим только чтения» для теста: любой изменяющий запрос к API перехватывается и НЕ доходит
     * до сервера, а его адрес записывается в {@link #attemptedWrites}.
     *
     * <p>Зачем. В тестах валидации мы нажимаем «Save»/«Create» на пустой или неверной форме и ждём, что
     * форма сама остановит пользователя. Если же валидация сломана, запрос ушёл бы на общий staging и
     * создал мусорную запись. Со страховкой данные не меняются в любом случае, а тест заодно может
     * проверить главное: «запрос не отправлялся» ({@link #assertNothingWasSent(String)}).
     */
    protected void guardWrites() {
        page.route("**/api/**", route -> {
            String method = route.request().method();
            if (method.equals("GET") || method.equals("OPTIONS") || method.equals("HEAD")) {
                route.resume();
            } else {
                attemptedWrites.add(method + " " + route.request().url());
                route.abort();
            }
        });
    }

    /** Проверка для тестов валидации: форма не должна была отправить на сервер ни одного изменяющего запроса. */
    protected void assertNothingWasSent(String what) {
        org.junit.jupiter.api.Assertions.assertTrue(attemptedWrites.isEmpty(),
                what + ": форма должна была остановить отправку, но запрос ушёл на сервер: " + attemptedWrites);
    }

    // ------------------------------------------------------------------ общие проверки списков

    /** Открывает страницу-список и проверяет, что таблица загрузилась и в ней есть все ожидаемые колонки. */
    protected AdminPage openList(AdminPages target) {
        AdminPage admin = new AdminPage(page).open(target);
        assertColumns(admin, target.columns);
        return admin;
    }

    /** Колонки сравниваются без учёта регистра: часть таблиц пишет заголовки КАПСОМ, часть — обычным текстом. */
    protected void assertColumns(AdminPage admin, List<String> expected) {
        List<String> actual = admin.table().headers().stream().map(h -> h.toLowerCase(Locale.ROOT)).toList();
        for (String column : expected) {
            org.junit.jupiter.api.Assertions.assertTrue(actual.contains(column.toLowerCase(Locale.ROOT)),
                    "В таблице на " + page.url() + " нет колонки «" + column + "». Есть: " + actual);
        }
    }

    /**
     * Проверяет, что на странице видны все перечисленные подписи (фильтры, кнопки, названия блоков).
     * Данные блоков подгружаются с сервера не мгновенно, поэтому каждая подпись ожидается до 20 секунд.
     * Регистр не учитывается: многие заголовки набраны обычным текстом, а КАПСОМ их делает CSS.
     */
    protected void assertTextsPresent(AdminPage admin, String... texts) {
        for (String text : texts) {
            try {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(admin.main()).containsText(text,
                        new com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions().setTimeout(20_000).setIgnoreCase(true));
            } catch (AssertionError notFound) {
                throw new AssertionError("На странице " + page.url() + " не найдена подпись «" + text + "»");
            }
        }
    }

    /** Уникальное имя тестовой сущности: «AUTOTEST brand 1732690000000» — не пересечётся с прошлыми прогонами. */
    protected static String autotestName(String what) {
        return AUTOTEST_PREFIX + " " + what + " " + System.currentTimeMillis();
    }
}
