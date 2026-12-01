package uz.aros.autotests.reporting;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Превращает «простыню» исключения Playwright/JUnit в понятную причину падения.
 *
 * <p>Сырое сообщение Playwright длинное, с технической трассировкой и call log. Для отчёта нам нужно три вещи:
 * <b>что произошло</b> простыми словами, <b>технические детали</b> (ожидали/получили) и
 * <b>какой элемент</b> искали.
 */
public final class FailureAnalyzer {

    private static final Pattern PW_MESSAGE = Pattern.compile("message='([^\\n]*?)'?\\s*(?:\\n|$)");

    /** @param headline что произошло (на языке отчётов, см. {@link Lang}); @param detail технические детали; @param element локатор; @param location место в тесте */
    public record Reason(String headline, String detail, String element, String location) {
        public static Reason of(String headline) {
            return new Reason(headline, "", "", "");
        }
    }

    private FailureAnalyzer() {
    }

    public static Reason analyze(Throwable t) {
        if (t == null) return Reason.of(Lang.t("Причина неизвестна", "Sababi noma'lum"));
        String raw = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();

        // Playwright кладёт текст в формате "Error { message='...' ... }" — достаём сам message
        Matcher pw = PW_MESSAGE.matcher(raw);
        String body = raw;
        if (raw.startsWith("Error {") && pw.find()) {
            body = pw.group(1) + (raw.contains("Call log:") ? "\nCall log:" + raw.substring(raw.indexOf("Call log:") + 9) : "");
        }

        String[] parts = body.split("Call log:", 2);
        String head = parts[0].strip();
        String callLog = parts.length > 1 ? parts[1] : "";

        String element = "";
        Matcher w = Pattern.compile("waiting for ([^\\n]+)").matcher(callLog);
        if (w.find()) element = shorten(w.group(1).strip(), 240);

        String headline = classify(t, head, callLog);
        String detail = shorten(head.replaceAll("\\s+", " "), 320);
        // Если headline уже сказал всё, дублировать «Timeout 10000ms exceeded.» незачем
        if (detail.equalsIgnoreCase(headline)) detail = "";
        return new Reason(headline, detail, element, location(t));
    }

    private static String classify(Throwable t, String head, String callLog) {
        String h = head.toLowerCase();
        String n = t.getClass().getName();
        if (h.contains("strict mode violation")) return Lang.t("Локатор нашёл несколько элементов вместо одного", "Lokator bitta o'rniga bir nechta elementni topdi");
        if (h.contains("to be visible") || h.contains("expected to be visible")) return Lang.t("Элемент не появился на странице", "Element sahifada paydo bo'lmadi");
        if (h.contains("to be hidden") || h.contains("not to be visible")) return Lang.t("Элемент остался на странице, хотя должен был исчезнуть", "Element yo'qolishi kerak edi, lekin sahifada qoldi");
        if (h.contains("to have text") || h.contains("to contain text") || h.contains("containtext") || h.contains("have text"))
            return Lang.t("Текст на странице не совпал с ожидаемым", "Sahifadagi matn kutilganiga mos kelmadi");
        if (h.contains("to have value")) return Lang.t("Значение поля не совпало с ожидаемым", "Maydon qiymati kutilganiga mos kelmadi");
        if (h.contains("to have count")) return Lang.t("Количество элементов не совпало с ожидаемым", "Elementlar soni kutilganiga mos kelmadi");
        if (h.contains("to have url") || h.contains("waitforurl")) return Lang.t("Адрес страницы не совпал с ожидаемым", "Sahifa manzili kutilganiga mos kelmadi");
        if (h.contains("to have attribute")) return Lang.t("Атрибут элемента не совпал с ожидаемым", "Element atributi kutilganiga mos kelmadi");
        if (callLog.contains("intercepts pointer events")) return Lang.t("Клик не прошёл: элемент перекрыт другим (всплывающее окно/тост)", "Bosish o'tmadi: element boshqasi bilan to'sib qo'yilgan (qalqib chiquvchi oyna/toast)");
        if (n.contains("TimeoutError") || h.contains("timeout")) {
            Matcher m = Pattern.compile("(\\d+)\\s*ms").matcher(head);
            return m.find()
                    ? Lang.t("Не дождались элемента или действия за " + m.group(1) + " мс", "Element yoki amal " + m.group(1) + " ms ichida kutib olinmadi")
                    : Lang.t("Не дождались элемента или действия", "Element yoki amal kutib olinmadi");
        }
        if (n.contains("AssertionFailedError") || n.contains("AssertionError")) return Lang.t("Проверка не прошла", "Tekshiruv o'tmadi");
        if (h.contains("err_internet_disconnected") || h.contains("err_name_not_resolved")) return Lang.t("Нет сети / сайт недоступен", "Tarmoq yo'q / sayt mavjud emas");
        if (h.contains("err_connection") || h.contains("net::err")) return Lang.t("Сетевая ошибка при открытии страницы", "Sahifani ochishda tarmoq xatosi");
        if (n.contains("IndexOutOfBounds")) return Lang.t("На странице меньше элементов, чем ожидалось", "Sahifada kutilganidan kamroq element bor");
        if (n.contains("NullPointer")) return Lang.t("Ошибка в коде теста (NullPointer)", "Test kodida xato (NullPointer)");
        return Lang.t("Ошибка: ", "Xato: ") + t.getClass().getSimpleName();
    }

    /** Первая строка стека внутри тестов проекта: {@code CartTest.java:73}. */
    static String location(Throwable t) {
        for (StackTraceElement e : t.getStackTrace()) {
            if (e.getClassName().startsWith("uz.aros.autotests.tests")) {
                return e.getFileName() + ":" + e.getLineNumber();
            }
        }
        for (StackTraceElement e : t.getStackTrace()) {
            if (e.getClassName().startsWith("uz.aros.autotests")) {
                return e.getFileName() + ":" + e.getLineNumber();
            }
        }
        return "";
    }

    private static String shorten(String s, int max) {
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }
}
