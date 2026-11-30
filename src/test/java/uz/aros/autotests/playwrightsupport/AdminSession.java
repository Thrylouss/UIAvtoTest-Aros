package uz.aros.autotests.playwrightsupport;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uz.aros.autotests.config.EnvConfig;
import uz.aros.autotests.pages.admin.AdminLoginPage;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Разовый вход в АДМИНКУ с сохранением сессии в файл — «близнец» {@link AuthSession} для витрины.
 *
 * <p><b>Зачем.</b> В админке десятки страниц, и почти каждому тесту нужен вошедший сотрудник. Входить через
 * форму перед каждым тестом — это +3–5 секунд на тест и лишняя нагрузка на общий staging. Поэтому входим
 * ОДИН раз за прогон, сохраняем «storage state» в {@code target/auth/admin.json} и каждый следующий тест
 * открываем уже с этим файлом.
 *
 * <p><b>Где админка хранит сессию.</b> В {@code localStorage} под ключом {@code user} (cookies не
 * используются), язык интерфейса — под ключом {@code lang} (JSON-строка: {@code "en"}, {@code "ru"},
 * {@code "uz"}). Storage state Playwright сохраняет localStorage целиком, поэтому отдельно с токеном
 * возиться не нужно.
 *
 * <p><b>Язык.</b> Тест-кейсы админки в Excel описаны английскими подписями (Create, Save, Filter…), поэтому
 * автотесты всегда работают на английском интерфейсе: язык фиксируется перед сохранением сессии и
 * дополнительно выставляется при открытии каждой страницы (см. {@link #LANG_INIT_SCRIPT}) — иначе один
 * тест, переключивший язык, «сломал» бы подписи всем следующим.
 */
public final class AdminSession {

    private static final Logger log = LoggerFactory.getLogger("QA");
    private static final Path STATE_FILE = Path.of("target", "auth", "admin.json");

    /** Язык интерфейса, на котором написаны локаторы админ-тестов. */
    public static final String LANG = "en";

    /**
     * Скрипт, который браузер выполняет ДО загрузки каждой страницы: ставит язык админки, если он ещё не
     * выбран в этой вкладке. Проверка «если не выбран» важна — тест смены языка (GEN-005) должен иметь
     * возможность переключить его, и после перезагрузки страницы выбор не должен затираться.
     */
    public static final String LANG_INIT_SCRIPT = """
            (() => {
              try {
                if (location.hostname.indexOf('admin') === -1) return;
                if (!sessionStorage.getItem('__qa_lang_set')) {
                  localStorage.setItem('lang', JSON.stringify('%s'));
                  sessionStorage.setItem('__qa_lang_set', '1');
                }
              } catch (e) { /* страница без доступа к storage (about:blank) — пропускаем */ }
            })();
            """.formatted(LANG);

    private static volatile boolean ready;

    private AdminSession() {
    }

    /** Путь к файлу сессии администратора; при первом вызове за прогон выполняет вход через форму. */
    public static synchronized Path adminState() {
        if (ready && Files.exists(STATE_FILE)) {
            return STATE_FILE;
        }
        try {
            Files.createDirectories(STATE_FILE.getParent());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Не удалось создать папку для сессии: " + e.getMessage(), e);
        }
        log.info("🔐 Вход в админку (один раз за прогон), сессия будет переиспользована…");
        BrowserContext context = PlaywrightManager.browser().newContext(new Browser.NewContextOptions()
                .setViewportSize(1440, 900).setLocale("ru-RU"));
        context.setDefaultTimeout(20_000);
        context.addInitScript(LANG_INIT_SCRIPT);
        try {
            Page page = context.newPage();
            new AdminLoginPage(page).open()
                    .login(EnvConfig.adminUsername(), EnvConfig.adminPassword())
                    .assertLoggedIn();
            context.storageState(new BrowserContext.StorageStateOptions().setPath(STATE_FILE));
            ready = true;
            log.info("🔐 Вход в админку выполнен, сессия сохранена: {}", STATE_FILE);
        } finally {
            context.close();
        }
        return STATE_FILE;
    }

    /** Сбросить сохранённую сессию (например, после теста выхода: сервер мог отозвать токен). */
    public static synchronized void invalidate() {
        ready = false;
    }
}
