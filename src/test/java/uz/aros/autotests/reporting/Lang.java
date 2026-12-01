package uz.aros.autotests.reporting;

import uz.aros.autotests.config.EnvConfig;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Язык ОТЧЁТОВ автотестов (консоль, HTML-отчёт, сообщения и отчёты Telegram-бота): русский или узбекский.
 *
 * <p><b>Важно: это не язык сайта.</b> Язык, на котором тесты открывают витрину, задаёт {@code BASE_URL} (…/ru) —
 * см. {@link EnvConfig#locale()}. А этот переключатель меняет только то, что читают люди: итоги прогона, причины
 * падений, названия модулей и тест-кейсов. Так узбекоязычные разработчики могут запускать те же тесты и читать
 * отчёт на своём языке.
 *
 * <p><b>Как включить.</b> Переменная {@code QA_LANG=uz} (в {@code .env}, в окружении или флагом {@code -DQA_LANG=uz});
 * по умолчанию — русский. В Telegram-боте язык выбирается командой {@code /lang uz} / {@code /lang ru} — бот передаёт
 * его в запускаемый прогон сам.
 *
 * <p><b>Как переводить.</b> Пары «по-русски / по-узбекски» лежат прямо в коде рядом друг с другом:
 * {@code Lang.t("Проверка не прошла", "Tekshiruv o'tmadi")} — новичку не нужно искать перевод в отдельных файлах.
 * Исключение — названия тест-кейсов: их сотни, и узбекские версии уже есть в {@code docs/test-cases/*_UZ.xlsx}.
 * Скрипт {@code tools/build_uz_titles.py} собирает их в {@code src/test/resources/i18n/case-titles-uz.properties},
 * а этот класс их читает. Сообщения внутри самих проверок (assert-тексты тестов) остаются русскими.
 */
public final class Lang {

    private static final Properties CASE_TITLES_UZ = load("/i18n/case-titles-uz.properties");

    private Lang() {
    }

    /** Язык отчётов текущего прогона: {@code uz} или {@code ru}. */
    public static String current() {
        return normalize(EnvConfig.optional("QA_LANG"));
    }

    /** Приводит любое написание к {@code uz} или {@code ru}: «uz», «UZ», «o'z», «oz», «uzb» → uz; всё остальное → ru. */
    public static String normalize(String lang) {
        String l = lang == null ? "" : lang.trim().toLowerCase(java.util.Locale.ROOT).replace("'", "").replace("ʻ", "");
        return l.equals("uz") || l.equals("oz") || l.equals("uzb") || l.equals("ozb") ? "uz" : "ru";
    }

    public static boolean uz() {
        return current().equals("uz");
    }

    /** Текст на языке отчётов текущего прогона. */
    public static String t(String ru, String uz) {
        return uz() ? uz : ru;
    }

    /** Текст на явно заданном языке — для Telegram-бота, где у каждого чата свой язык. */
    public static String t(String lang, String ru, String uz) {
        return "uz".equals(normalize(lang)) ? uz : ru;
    }

    /**
     * Название тест-кейса для отчёта: на узбекском — из UZ-версии Excel (а для доп. проверок «…-X01» — из словаря
     * скрипта), на русском — как в {@code @DisplayName}. Если перевода нет — остаётся русское название.
     *
     * @param admin кейс админки (тег {@code admin}) — ID кейсов витрины и админки пересекаются (AUTH-001 есть в обоих)
     */
    public static String caseTitle(String caseId, boolean admin, String russianTitle) {
        if (!uz() || caseId == null) return russianTitle;
        String uzTitle = CASE_TITLES_UZ.getProperty((admin ? "admin." : "site.") + caseId);
        return uzTitle == null || uzTitle.isBlank() ? russianTitle : uzTitle;
    }

    private static Properties load(String resource) {
        Properties p = new Properties();
        try (InputStream in = Lang.class.getResourceAsStream(resource)) {
            if (in != null) p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (java.io.IOException ignored) {
            // нет файла переводов — отчёт просто останется с русскими названиями кейсов
        }
        return p;
    }
}
