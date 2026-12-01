package uz.aros.autotests.reporting;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Расшифровка префиксов ID тест-кейсов (AUTH-001 → «Авторизация и сессия») — такие же названия модулей, как в Excel. */
public final class ModuleNames {

    /** ID кейса: AUTH-001 или дополнительная проверка AUTH-X01 (добавлена автором автотестов, в Excel её не было). */
    public static final Pattern CASE_ID = Pattern.compile("^([A-Z0-9]{2,5})-(X?\\d{2,3})$");

    private static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("AUTH", "Авторизация и сессия");
        NAMES.put("HDR", "Шапка, футер и навигация");
        NAMES.put("HOME", "Главная страница");
        NAMES.put("CAT", "Каталог и фильтры");
        NAMES.put("MDL", "Подбор по модели устройства");
        NAMES.put("SRCH", "Поиск");
        NAMES.put("PDP", "Карточка товара");
        NAMES.put("FAV", "Избранное");
        NAMES.put("CART", "Корзина");
        NAMES.put("CHK", "Оформление заказа");
        NAMES.put("ORD", "Мои заказы");
        NAMES.put("PRF", "Личные данные и адреса");
        NAMES.put("PTS", "Баллы");
        NAMES.put("WLT", "Мой кошелёк (долг)");
        NAMES.put("NTF", "Уведомления");
        NAMES.put("REQ", "Мои запросы");
        NAMES.put("SPC", "Спецзаказ");
        NAMES.put("MST", "Роль «Мастер»");
        NAMES.put("L10N", "Локализация");
        NAMES.put("MOB", "Мобильная версия");
        NAMES.put("GEN", "Общие проверки");
        NAMES.put("ADM", "Админ-панель");
        // --- Модули админки (префиксы ID из Aros_Regression_Admin.xlsx). Префиксы AUTH, ORD, REQ и GEN есть и у
        // витрины — в отчёте они попадают в одноимённые модули выше; различить сайты можно по тегу admin.
        NAMES.put("DASH", "Админка · Главная (Dashboard)");
        NAMES.put("PINC", "Админка · Приход товара");
        NAMES.put("PRICE", "Админка · Установка цен");
        NAMES.put("INV", "Админка · Инвентаризация");
        NAMES.put("TRF", "Админка · Перемещение товара");
        NAMES.put("PVAR", "Админка · Варианты товара");
        NAMES.put("DISC", "Админка · Скидки и акции");
        NAMES.put("PROD", "Админка · Товары и варианты");
        NAMES.put("DIR", "Админка · Справочники");
        NAMES.put("SW", "Админка · Окно продаж");
        NAMES.put("RET", "Админка · Возврат товара");
        NAMES.put("BIL", "Админка · Касса и финансы");
        NAMES.put("USR", "Админка · Пользователи и роли");
        NAMES.put("WH", "Админка · Склады");
        NAMES.put("CUR", "Админка · Валюта");
        NAMES.put("BAN", "Админка · Баннеры");
        NAMES.put("DEBT", "Админка · Долг и кошелёк");
        NAMES.put("MSG", "Админка · Сообщения");
        NAMES.put("PERM", "Админка · Права доступа");
        NAMES.put("REP", "Админка · Отчёты");
        NAMES.put("E2E", "Админка · Сквозные сценарии");
    }

    /** Те же модули по-узбекски (для отчётов с QA_LANG=uz) — названия сверены с UZ-версиями Excel. */
    private static final Map<String, String> NAMES_UZ = new LinkedHashMap<>();

    static {
        NAMES_UZ.put("AUTH", "Avtorizatsiya va sessiya");
        NAMES_UZ.put("HDR", "Sarlavha, futer va navigatsiya");
        NAMES_UZ.put("HOME", "Bosh sahifa");
        NAMES_UZ.put("CAT", "Katalog va filtrlar");
        NAMES_UZ.put("MDL", "Qurilma modeli bo'yicha tanlash");
        NAMES_UZ.put("SRCH", "Qidiruv");
        NAMES_UZ.put("PDP", "Tovar kartasi");
        NAMES_UZ.put("FAV", "Sevimlilar");
        NAMES_UZ.put("CART", "Savat");
        NAMES_UZ.put("CHK", "Buyurtmani rasmiylashtirish");
        NAMES_UZ.put("ORD", "Mening buyurtmalarim");
        NAMES_UZ.put("PRF", "Shaxsiy ma'lumotlar va manzillar");
        NAMES_UZ.put("PTS", "Ballar");
        NAMES_UZ.put("WLT", "Mening hamyonim (qarz)");
        NAMES_UZ.put("NTF", "Bildirishnomalar");
        NAMES_UZ.put("REQ", "Mening so'rovlarim");
        NAMES_UZ.put("SPC", "Maxsus buyurtma");
        NAMES_UZ.put("MST", "«Usta» roli");
        NAMES_UZ.put("L10N", "Lokalizatsiya");
        NAMES_UZ.put("MOB", "Mobil versiya");
        NAMES_UZ.put("GEN", "Umumiy tekshiruvlar");
        NAMES_UZ.put("ADM", "Admin panel");
        NAMES_UZ.put("DASH", "Admin · Bosh sahifa (Dashboard)");
        NAMES_UZ.put("PINC", "Admin · Tovar kirimi");
        NAMES_UZ.put("PRICE", "Admin · Narx o'rnatish");
        NAMES_UZ.put("INV", "Admin · Inventarizatsiya");
        NAMES_UZ.put("TRF", "Admin · Tovar ko'chirish");
        NAMES_UZ.put("PVAR", "Admin · Tovar variantlari");
        NAMES_UZ.put("DISC", "Admin · Chegirmalar va aksiyalar");
        NAMES_UZ.put("PROD", "Admin · Tovarlar va variantlar");
        NAMES_UZ.put("DIR", "Admin · Ma'lumotnomalar");
        NAMES_UZ.put("SW", "Admin · Sotuv oynasi");
        NAMES_UZ.put("RET", "Admin · Tovar qaytarish");
        NAMES_UZ.put("BIL", "Admin · Kassa va moliya");
        NAMES_UZ.put("USR", "Admin · Foydalanuvchilar va rollar");
        NAMES_UZ.put("WH", "Admin · Omborlar");
        NAMES_UZ.put("CUR", "Admin · Valyuta");
        NAMES_UZ.put("BAN", "Admin · Bannerlar");
        NAMES_UZ.put("DEBT", "Admin · Qarz va hamyon");
        NAMES_UZ.put("MSG", "Admin · Xabarlar");
        NAMES_UZ.put("PERM", "Admin · Kirish huquqlari");
        NAMES_UZ.put("REP", "Admin · Hisobotlar");
        NAMES_UZ.put("E2E", "Admin · Uchidan-uchiga ssenariylar");
    }

    private ModuleNames() {
    }

    /** Возвращает ID кейса, если строка похожа на него, иначе null. */
    public static String asCaseId(String tag) {
        return tag != null && CASE_ID.matcher(tag).matches() ? tag : null;
    }

    /** Модуль кейса на языке отчётов ({@link Lang}). */
    public static String moduleOf(String caseId) {
        String other = Lang.t("Прочее", "Boshqa");
        if (caseId == null) return other;
        Matcher m = CASE_ID.matcher(caseId);
        if (!m.matches()) return other;
        Map<String, String> names = Lang.uz() ? NAMES_UZ : NAMES;
        return names.getOrDefault(m.group(1), NAMES.getOrDefault(m.group(1), m.group(1)));
    }
}
