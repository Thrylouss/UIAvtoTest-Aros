#!/usr/bin/env python3
"""
Собирает узбекские названия тест-кейсов для отчётов автотестов.

Отчёты (консоль, HTML, Telegram) умеют говорить по-узбекски — переключатель QA_LANG=uz (см. reporting/Lang.java).
Названия кейсов при этом берутся НЕ из @DisplayName (они русские), а из готовых узбекских версий Excel:
  docs/test-cases/Aros_Regression_Storefront_Master_UZ.xlsx  → ключи site.<ID>
  docs/test-cases/Aros_Regression_Admin_UZ.xlsx              → ключи admin.<ID>
ID кейсов витрины и админки пересекаются (AUTH-001 есть в обоих файлах), поэтому у ключа есть префикс сайта.

Дополнительных проверок (ID вида CAT-X03) в Excel нет — их узбекские названия лежат в словаре EXTRA ниже.
Сайт для них скрипт определяет сам: по папке, где лежит тест (tests/admin или tests/storefront).

Результат: src/test/resources/i18n/case-titles-uz.properties (UTF-8). Запуск из корня проекта:
    .venv/bin/python tools/build_uz_titles.py
Перезапускайте после изменений в UZ-Excel или после добавления новых доп. проверок (скрипт подскажет, каких
переводов не хватает).
"""
import re
import sys
from pathlib import Path

import openpyxl

ROOT = Path(__file__).resolve().parent.parent
TESTS = ROOT / "src/test/java/uz/aros/autotests/tests"
OUT = ROOT / "src/test/resources/i18n/case-titles-uz.properties"
SOURCES = {
    "site": ROOT / "docs/test-cases/Aros_Regression_Storefront_Master_UZ.xlsx",
    "admin": ROOT / "docs/test-cases/Aros_Regression_Admin_UZ.xlsx",
}

# Узбекские названия дополнительных проверок (их нет в Excel). Ключ — ID; если такой ID есть и у витрины, и у
# админки (AUTH-X02), ключ пишется с префиксом сайта: "site.AUTH-X02" / "admin.AUTH-X02".
EXTRA = {
    "admin.AUTH-X01": "Parolni tiklash sahifasi shablon emas: «Shadcn Admin», email va ro'yxatdan o'tish havolasisiz",
    "admin.AUTH-X02": "Kirish sahifasidagi «Terms of Service» va «Privacy Policy» havolalari mavjud sahifalarga olib boradi",
    "site.AUTH-X02": "To'g'ridan-to'g'ri havola bilan ochilgan profil sahifasidan chiqish bo'sh ekran qoldirmaydi",
    "AUTH-X03": "Mehmon yopiq sahifadan kirish yoki bosh sahifaga o'tkaziladi, bo'sh ekranda qolmaydi",
    "BAN-X01": "Bannerlar: turi, holati va omborlari bilan ro'yxat; qatorlarda o'chirish tugmasi",
    "BAN-X02": "Tavsifi va rasmi bo'lmagan bannerni yaratib bo'lmaydi",
    "BIL-X01": "Kassalar: ro'yxat va holatlari bilan kassa hujjatlari sahifasi",
    "CAT-X01": "Natijalarda narxi «0 so'm» bo'lgan tovarlar yo'q",
    "CAT-X02": "Saralash menyusi bandlarida imlo xatolari yo'q",
    "CAT-X03": "«Katalog» oynasidagi qidiruv: kategoriyani topadi, mos qismini belgilaydi va uni ochadi",
    "CAT-X04": "Kategoriya yo'l-ko'rsatkichi (breadcrumb) — bosh sahifadan joriy kategoriyagacha to'liq zanjir",
    "CAT-X05": "Filtrdagi kategoriya nomlari sayt tilida (/ru sahifada — ruscha)",
    "CAT-X06": "Filtr bo'limlari «Yana N ta»siz: barcha variantlar joyida, qidiruv — faqat 6 tadan ko'p bo'lsa",
    "CUR-X01": "Valyuta kurslari: kurslar ro'yxati va valyuta tanlanadigan yaratish oynasi",
    "DIR-X01": "Ishlab chiqaruvchilar: variantlar soni bilan ro'yxat, qidiruv va majburiy maydonlar",
    "DIR-X02": "Ro'yxatdagi brendni o'chirish tugmasi brendni haqiqatan o'chiradi",
    "DIR-X03": "Ishlab chiqaruvchi: rasmsiz yaratish va ro'yxatdan o'chirish",
    "DISC-X01": "Chegirmalar: holatlar va filtrlar bilan aksiyalar ro'yxati",
    "DISC-X02": "Bo'sh aksiyani saqlab bo'lmaydi; forma B2C/B2M/B2B narxlari va foizni ko'rsatadi",
    "FAV-X01": "Mehmon sarlavhadagi «yurakcha»ni bossa, kirish oynasini ko'radi",
    "GEN-X01": "Yon menyu: 13 ta guruh va barcha bandlar admin panel xaritasidagi sahifalarga olib boradi",
    "GEN-X02": "Yon menyuni yig'ish va yoyish",
    "GEN-X03": "Jadvallarda «xom» qiymatlar yo'q: hamyon holati «free» tarjima qilinishi kerak",
    "GEN-X04": "Mavjud bo'lmagan manzil bosh sahifaga qaytish tugmasi bilan 404 sahifasini ko'rsatadi",
    "GEN-X05": "Admin panelda mustaqil ro'yxatdan o'tish sahifasi /sign-up yo'q",
    "GEN-X06": "Sarlavhadagi qidiruv joriy ro'yxatni filtrlaydi va sahifa manziliga yoziladi",
    "INV-X01": "Inventarizatsiya: ro'yxat, filtrlar va ombor tanlanmasdan ishga tushirib bo'lmaydi",
    "L10N-X01": "/ru katalogidagi narx filtrida o'zbekcha «so'm» yozuvlari yo'q",
    "L10N-X02": "/ru sahifalarda sarlavhadagi qidiruv maydonining yozuvi (placeholder) ruscha",
    "MSG-X01": "Push-xabarnomalar ro'yxati: ustunlar, filtrlar va holatlar",
    "ORD-X01": "Buyurtmalarni «Completed» holati bo'yicha filtrlash faqat bajarilganlarini qoldiradi",
    "ORD-X02": "Buyurtma cheki interfeys tilida (inglizcha) chiqadi, o'zbekcha emas",
    "PINC-X01": "Yetkazib beruvchi va valyutasiz kirim saqlanmaydi",
    "PINC-X02": "Kirim formasi: yetkazib berish va narxlar bloklari, qator tugmalari va narx hisoblash ustunlari",
    "PRICE-X01": "Bo'sh narx hujjatini saqlab ham, o'tkazib ham bo'lmaydi; o'tkazilgan hujjat faqat ko'rish uchun",
    "PROD-X01": "Nomi, brendi va kategoriyasi bo'lmagan tovarni yaratib bo'lmaydi",
    "PROD-X02": "Tovar kartasi: General va Variations tablari, tovar maydonlari to'ldirilgan",
    "PROD-X03": "Tovarni ID bo'yicha qidirish aynan shu tovarni topadi",
    "PROD-X04": "Yangi variantning bo'sh «Check name» maydoni avtomatik to'ldiriladi",
    "PVAR-X01": "Tovar variantlari: ehtiyoj ustunlari va ommaviy amallar tugmalari",
    "REP-X01": "Material / Profit / MML hisobot formalari parametrlar va «Generate» tugmasi bilan ochiladi",
    "REP-X02": "Chegirmalar hisoboti: filtrlar, guruhlar bo'yicha foizlar va «Calculate» bosilguncha bo'sh jadval",
    "REP-X03": "Buyurtma sikli hisobotlari: 8 ta tab va umumiy ko'rsatkichlar",
    "REQ-X01": "Maxsus buyurtmalar: hisoblagichli holat tablari va filtrlar",
    "RET-X01": "Mijoz va buyurtma qatorlari tanlanmaguncha qaytarishni rasmiylashtirib bo'lmaydi",
    "SW-X01": "Sotuv oynasining bo'sh hujjatini saqlab ham, mijozga yuborib ham bo'lmaydi",
    "SW-X02": "Saqlangan hujjat holati so'z bilan yozilgan, «order.table.saved» tarjima kaliti bilan emas",
    "TRF-X01": "Bo'sh ko'chirishni saqlab bo'lmaydi; tovar so'rovi ikkala omborni tanlashni talab qiladi",
    "TRF-X02": "Ko'chirish kartasi: omborlar, holat, ijrochi, tovarlar va amal tugmalari",
    "USR-X01": "Foydalanuvchi kartasi: shaxsiy ma'lumotlar, akkaunt holati, balans",
    "USR-X02": "Foydalanuvchi arizalari: ustunlar, holatlar va ariza turlari",
    "WH-X01": "Ombor xodimi formasi xatolari interfeys tilida (faqat o'zbekcha emas)",
}

TAG_RE = re.compile(r'@Tag\("([A-Z0-9]{2,5}-X?\d{2,3})"\)')


def extra_ids_by_site():
    """{ "site"|"admin": {ID доп. проверок} } — по папке, где лежит тест."""
    found = {"site": set(), "admin": set()}
    for path in TESTS.rglob("*.java"):
        site = "admin" if "/tests/admin/" in path.as_posix() else "site"
        for cid in TAG_RE.findall(path.read_text(encoding="utf-8")):
            if "-X" in cid:
                found[site].add(cid)
    return found


def escape(value):
    """Экранирование для .properties: обратный слэш, перевод строки и ведущие пробелы."""
    return str(value).replace("\\", "\\\\").replace("\n", " ").strip()


def main():
    lines = ["# Узбекские названия тест-кейсов для отчётов (QA_LANG=uz).",
             "# ФАЙЛ СОБИРАЕТСЯ АВТОМАТИЧЕСКИ: .venv/bin/python tools/build_uz_titles.py — руками не правьте,",
             "# переводы доп. проверок (…-X01) — в словаре EXTRA внутри скрипта, остальное — в UZ-версиях Excel.", ""]
    count = 0
    for site, xlsx in SOURCES.items():
        ws = openpyxl.load_workbook(xlsx, read_only=True)["Test-keyslar"]
        header = [c for c in next(ws.iter_rows(min_row=1, max_row=1, values_only=True))]
        col = header.index("Test-keys nomi")
        for row in ws.iter_rows(min_row=2, values_only=True):
            if row[0] and row[col]:
                lines.append(f"{site}.{str(row[0]).strip()}={escape(row[col])}")
                count += 1

    missing = []
    for site, ids in extra_ids_by_site().items():
        for cid in sorted(ids):
            title = EXTRA.get(f"{site}.{cid}") or EXTRA.get(cid)
            if title:
                lines.append(f"{site}.{cid}={escape(title)}")
                count += 1
            else:
                missing.append(f"{site}.{cid}")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Записано {count} названий → {OUT.relative_to(ROOT)}")
    if missing:
        print("НЕТ ПЕРЕВОДА для доп. проверок (добавьте в EXTRA):", ", ".join(missing))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
