package uz.aros.autotests.tests.storefront.catalog;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import uz.aros.autotests.annotations.P1;
import uz.aros.autotests.annotations.P2;
import uz.aros.autotests.annotations.P3;
import uz.aros.autotests.base.BaseUiTest;
import uz.aros.autotests.i18n.Text;
import uz.aros.autotests.pages.storefront.CatalogPage;
import uz.aros.autotests.pages.storefront.HomePage;
import uz.aros.autotests.pages.storefront.components.Header;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Каталог: меню категорий, фильтры, сортировка, «Показать ещё». Для стабильности работаем с выдачей по запросу «akkumulyator». */
@Epic("Storefront")
@Feature("Каталог и фильтры")
@Tag("catalog")
public class CatalogTest extends BaseUiTest {

    private static final String QUERY = "akkumulyator";

    @Test
    @Tag("CAT-001")
    @P1
    @DisplayName("CAT-001 · Меню «Каталог» открывается и показывает категории")
    void catalogMenuOpensWithCategories() {
        new HomePage(page).open();

        new Header(page).openCatalogMenu();

        assertThat(page.getByText(Pattern.compile("\\d+\\s+раздел")).first()).isVisible();
    }

    @Test
    @Tag("CAT-007")
    @P1
    @DisplayName("CAT-007 · Тумблер «Только в наличии» включён по умолчанию и переключается")
    void inStockToggleSwitches() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);

        assertThat(catalog.onlyInStockToggle()).isChecked();
        catalog.onlyInStockToggle().uncheck();
        catalog.settle();
        assertThat(catalog.onlyInStockToggle()).not().isChecked();
        catalog.assertHasResults();
    }

    @Test
    @Tag("CAT-008")
    @P2
    @DisplayName("CAT-008 · «Очистить все фильтры» сбрасывает выбранные фильтры")
    void clearAllFiltersResetsSelection() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        assertThat(catalog.clearFiltersButton()).isDisabled();

        catalog.filterCheckbox("Samsung").check();
        catalog.settle();
        assertThat(catalog.clearFiltersButton()).isEnabled();
        // Адрес обновляется с задержкой 500 мс после клика (AROS-2752) — ждём, а не проверяем мгновенно.
        catalog.waitForUrl(url -> url.contains("manufacture_brand="), "Выбранный бренд не попал в URL");

        catalog.clearFiltersButton().click();
        catalog.settle();

        assertThat(catalog.filterCheckbox("Samsung")).not().isChecked();
        catalog.waitForUrl(url -> !url.contains("manufacture_brand="), "После сброса бренд остался в URL");
    }

    @Test
    @Tag("CAT-009")
    @P2
    @DisplayName("CAT-009 · Сортировка «Сначала дешевые» упорядочивает цены по возрастанию")
    void sortingCheapFirst() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);

        catalog.sortBy(Text.SORT_CHEAP_FIRST);

        List<Long> prices = catalog.visiblePrices();
        List<Long> sorted = new ArrayList<>(prices);
        sorted.sort(Comparator.naturalOrder());
        Assertions.assertEquals(sorted, prices, "Цены не по возрастанию: " + prices);
    }

    @Test
    @Tag("CAT-010")
    @P2
    @DisplayName("CAT-010 · Сортировка «Сначала дорогие» упорядочивает цены по убыванию")
    void sortingExpensiveFirst() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);

        catalog.sortBy(Text.SORT_EXPENSIVE_FIRST);

        List<Long> prices = catalog.visiblePrices();
        List<Long> sorted = new ArrayList<>(prices);
        sorted.sort(Comparator.reverseOrder());
        Assertions.assertEquals(sorted, prices, "Цены не по убыванию: " + prices);
    }

    @Test
    @Tag("CAT-012")
    @P2
    @DisplayName("CAT-012 · «Показать ещё» подгружает следующую порцию товаров")
    void showMoreLoadsNextPage() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        int before = catalog.cardsCount();

        catalog.showMoreButton().click();

        page.waitForCondition(() -> catalog.cardsCount() > before);
        Assertions.assertTrue(catalog.cardsCount() > before, "После «Показать ещё» число карточек не выросло: было " + before);
    }

    @Test
    @Tag("CAT-015")
    @P3
    @DisplayName("CAT-015 · Выбранный фильтр сохраняется после перезагрузки страницы")
    void filtersSurviveReload() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        catalog.filterCheckbox("Samsung").check();
        catalog.settle();
        catalog.waitForUrl(url -> url.contains("manufacture_brand="), "Выбранный бренд не попал в URL");

        page.reload();
        new CatalogPage(page).waitUntilLoaded();

        assertThat(catalog.filterCheckbox("Samsung")).isChecked();
    }

    @Test
    @Tag("CAT-016")
    @P3
    @DisplayName("CAT-016 · Пустая выдача: сообщение и кнопка «Показать все»")
    void emptyResultShowsMessageAndShowAll() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery("zzzqqqxxx" + System.nanoTime() % 1000);

        catalog.assertNoResults();
        assertThat(page.getByText(Text.SHOW_ALL.get()).first()).isVisible();
    }

    @Test
    @Tag("CAT-017")
    @P3
    @DisplayName("CAT-017 · Хлебные крошки на странице товара ведут на главную")
    void breadcrumbsLeadHome() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        catalog.productCards().get(0).open();
        page.waitForURL(url -> url.contains("/product/"));
        new uz.aros.autotests.pages.storefront.ProductPage(page).title().waitFor();
        // Даём странице «ожить» (гидратация React): клик по ссылке до этого момента не срабатывает.
        page.waitForTimeout(1500);

        var homeLink = page.locator("a[href=\"" + java.net.URI.create(uz.aros.autotests.config.EnvConfig.baseUrl()).getPath() + "\"]")
                .filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText(Text.HOME_BREADCRUMB.get())).first();
        homeLink.click();

        page.waitForURL(url -> url.equals(uz.aros.autotests.config.EnvConfig.baseUrl()) || url.endsWith("/ru/") || url.endsWith("/ru"));
    }

    /** Найдено при автоматизации: в меню сортировки на /ru опечатка «Сначало» вместо «Сначала». */
    @Test
    @Tag("CAT-X02")
    @Tag("known-defect")
    @P3
    @DisplayName("CAT-X02 · Пункты меню сортировки без орфографических ошибок")
    void sortMenuHasNoTypos() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);

        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                new com.microsoft.playwright.Page.GetByRoleOptions().setName(Text.SORT.get())).click();
        page.getByText(Text.SORT_CHEAP_FIRST.get()).first().waitFor();

        Assertions.assertEquals(0, page.getByText("Сначало").count(),
                "ДЕФЕКТ: в меню сортировки опечатка «Сначало …» вместо «Сначала …»");
    }

    /** Найдено при автоматизации: товар «под заказ» показывается с ценой «0 сум», хотя включён «Только в наличии». */
    @Test
    @Tag("CAT-X01")
    @Tag("known-defect")
    @P2
    @DisplayName("CAT-X01 · В выдаче нет товаров с ценой «0 сум»")
    void noZeroPriceProductsInResults() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);

        List<String> zero = catalog.productCards().stream().filter(c -> c.currentPrice() == 0).map(c -> c.title()).toList();

        Assertions.assertTrue(zero.isEmpty(), "ДЕФЕКТ: в каталоге показаны товары с ценой 0 сум: " + zero);
    }

    @Test
    @Tag("CAT-004")
    @P1
    @DisplayName("CAT-004 · Фильтр по цене «от»: в выдаче остаются только товары не дешевле заданной суммы")
    void priceFromFilterWorks() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        catalog.settle();

        catalog.priceInputs().first().fill("100000");
        catalog.priceInputs().first().press("Enter");
        catalog.priceInputs().first().blur();
        catalog.settle();
        page.waitForTimeout(1500);

        List<Long> prices = catalog.visiblePrices();
        Assertions.assertFalse(prices.isEmpty(), "После фильтра цены «от 100 000» выдача пуста");
        Assertions.assertTrue(prices.stream().allMatch(price -> price >= 100_000),
                "В выдаче остались товары дешевле 100 000: " + prices);
    }

    @Test
    @Tag("CAT-006")
    @P3
    @DisplayName("CAT-006 · Цена «от» больше цены «до» не ломает страницу")
    void priceFromGreaterThanToDoesNotBreakPage() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY);
        catalog.settle();

        catalog.priceInputs().first().fill("999999999");
        catalog.priceInputs().first().press("Enter");
        catalog.priceInputs().first().blur();
        page.waitForTimeout(2000);

        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.BANNER)).isVisible();
        Assertions.assertFalse(page.locator("body").innerText().matches("(?s).*(undefined|NaN|Infinity).*"),
                "На странице видны технические значения undefined/NaN");
    }

    // ------------------------------------------------------------------ новое в AROS-2733 / AROS-2752

    @Test
    @Tag("CAT-X03")
    @P2
    @DisplayName("CAT-X03 · Поиск в окне «Каталог»: находит категорию, выделяет совпадение и открывает её")
    void catalogMenuSearchFindsAndOpensCategory() {
        new HomePage(page).open();
        Header header = new Header(page);
        header.openCatalogMenu();

        header.catalogSearchInput().fill("аккум");

        // Совпадение подсвечивается тегом <mark>; рядом с найденной категорией — путь к ней («… · Электроника»).
        assertThat(page.locator("mark").filter(new com.microsoft.playwright.Locator.FilterOptions()
                .setHasText(Pattern.compile("аккум", Pattern.CASE_INSENSITIVE))).first()).isVisible();
        var result = page.getByText("Аккумуляторы", new com.microsoft.playwright.Page.GetByTextOptions().setExact(true)).first();
        assertThat(result).isVisible();
        result.click();

        page.waitForURL(url -> url.contains("/filter?categories="));
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
                new com.microsoft.playwright.Page.GetByRoleOptions().setLevel(1))).hasText("Аккумуляторы");
    }

    @Test
    @Tag("CAT-X04")
    @P2
    @DisplayName("CAT-X04 · Хлебные крошки категории — полная цепочка от главной до текущей категории")
    void categoryBreadcrumbsShowFullChain() {
        new HomePage(page).open();
        Header header = new Header(page);
        header.openCatalogMenu();
        header.catalogSearchInput().fill("аккум");
        page.getByText("Аккумуляторы", new com.microsoft.playwright.Page.GetByTextOptions().setExact(true)).first().click();
        page.waitForURL(url -> url.contains("/filter?categories="));
        var heading = page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
                new com.microsoft.playwright.Page.GetByRoleOptions().setLevel(1));
        heading.waitFor();

        // Крошки стоят над заголовком: «Главная Страница / раздел / … / категория»; промежуточные звенья — ссылки
        // на родительские категории (filter?categories=…), последнее звено — текущая категория без ссылки.
        var crumbs = heading.locator("xpath=preceding::a[contains(@href,'/filter?categories=') or @href='"
                + java.net.URI.create(uz.aros.autotests.config.EnvConfig.baseUrl()).getPath() + "']");
        // Логотип в шапке — тоже ссылка на главную, но без текста: в крошки он не входит.
        List<String> links = crumbs.allInnerTexts().stream().map(String::trim).filter(t -> !t.isEmpty()).toList();
        Assertions.assertTrue(links.size() >= 3,
                "Ожидалась цепочка «Главная / родительские разделы / …» (минимум 3 ссылки), а есть: " + links);
        Assertions.assertEquals(Text.HOME_BREADCRUMB.get().toLowerCase(), links.get(0).toLowerCase(),
                "Цепочка должна начинаться с главной: " + links);
        Assertions.assertTrue(links.stream().skip(1).allMatch(l -> !l.isBlank()), "Пустое звено в крошках: " + links);
        Assertions.assertTrue(crumbs.last().getAttribute("href").contains("/filter?categories="),
                "Промежуточные звенья должны вести на родительские категории");
    }

    @Test
    @Tag("CAT-X05")
    @P3
    @DisplayName("CAT-X05 · Названия категорий в фильтре — на языке сайта (на /ru — по-русски)")
    void filterCategoryNamesFollowSiteLanguage() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY).waitForFilters();

        List<String> categories = catalog.filterSection("Категории").locator("[role=region] h5").allInnerTexts();
        Assertions.assertFalse(categories.isEmpty(), "В фильтре нет раздела «Категории»");
        Assertions.assertTrue(categories.contains("Аккумуляторы"),
                "На /ru категория должна называться по-русски («Аккумуляторы»), а в фильтре: " + categories);
    }

    @Test
    @Tag("CAT-X06")
    @P2
    @DisplayName("CAT-X06 · Разделы фильтра без «Yana N ta»: все варианты на месте, поиск — только где их больше 6")
    void filterSectionsShowAllOptionsWithSearch() {
        CatalogPage catalog = new CatalogPage(page).openWithQuery(QUERY).waitForFilters();

        for (String section : new String[]{"Производитель", "Категории", "Цвет", "Качество"}) {
            if (catalog.filterSection(section).count() == 0) continue;
            int options = catalog.filterSectionOptions(section).count();
            int search = catalog.filterSectionSearch(section).count();
            Assertions.assertTrue(options > 0, "В разделе «" + section + "» нет вариантов");
            Assertions.assertEquals(options > 6 ? 1 : 0, search,
                    "Раздел «" + section + "»: " + options + " вариантов — поиск должен быть только при > 6, а полей поиска: " + search);
            Assertions.assertEquals(0, catalog.filterSection(section).getByText(Pattern.compile("^(Yana \\d+ ta|Показать (все|ещё))$")).count(),
                    "В разделе «" + section + "» осталась кнопка раскрытия списка");
        }
        // Поиск внутри раздела сужает список вариантов.
        var names = catalog.filterSection("Производитель").locator("[role=region] h5");
        int before = names.count();
        String first = names.first().innerText().trim();
        catalog.filterSectionSearch("Производитель").fill(first);
        page.waitForCondition(() -> names.count() < before,
                new com.microsoft.playwright.Page.WaitForConditionOptions().setTimeout(5_000));
        assertThat(catalog.filterCheckbox(first)).isVisible();
    }
}
