package uz.aros.autotests.pages.admin.components;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import io.qameta.allure.Step;
import uz.aros.autotests.base.BasePage;

import java.util.regex.Pattern;

/**
 * «Каркас» админки, одинаковый на всех страницах: боковое меню слева и шапка сверху.
 *
 * <p>Что известно о вёрстке:
 * <ul>
 *   <li>боковое меню — {@code <aside>}; группы («Orders», «Reports»…) — кнопки, которые раскрывают список
 *       ссылок; у ссылки текущей страницы стоит {@code aria-current="page"};</li>
 *   <li>кнопка сворачивания меню — единственная кнопка без текста внутри {@code <aside>}; состояние
 *       запоминается в {@code localStorage["collapsed-sidebar"]};</li>
 *   <li>в шапке — поле «Search» и круглая кнопка с инициалами пользователя; по ней открывается меню:
 *       Language (Oʻz / Ru / En), Notifications, Theme, Printer settings, Logout.</li>
 * </ul>
 */
public class AdminShell extends BasePage {

    public AdminShell(Page page) {
        super(page);
    }

    public Locator sidebar() {
        return page.locator("aside");
    }

    /** Ссылка бокового меню по адресу страницы (надёжнее подписи: «Orders» есть и у группы, и у пункта). */
    public Locator sidebarLink(String path) {
        return sidebar().locator("a[href='" + path + "']");
    }

    @Step("Раскрыть группу меню «{group}»")
    public AdminShell expandGroup(String group) {
        Locator button = sidebar().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(group).setExact(true));
        if (!"true".equals(button.getAttribute("aria-expanded"))) {
            button.click();
        }
        return this;
    }

    /** Кнопка «свернуть/развернуть меню» — кнопка без текста в боковой панели. */
    public Locator collapseButton() {
        return sidebar().locator("button:visible").filter(new Locator.FilterOptions().setHasNotText(Pattern.compile("\\S"))).last();
    }

    public boolean isCollapsed() {
        return "true".equals(page.evaluate("() => localStorage.getItem('collapsed-sidebar')"));
    }

    public double sidebarWidth() {
        return sidebar().boundingBox().width;
    }

    // ------------------------------------------------------------------ шапка

    public Locator searchInput() {
        return page.locator("header input[placeholder='Search']");
    }

    /** Кнопка с инициалами пользователя (в шапке есть ещё скрытая кнопка мобильного меню — берём видимую). */
    public Locator avatarButton() {
        return page.locator("header button:visible").last();
    }

    @Step("Открыть меню пользователя (аватар в шапке)")
    public Locator openUserMenu() {
        // Если меню ещё закрывается после прошлого действия, клик по аватару попадёт «в закрывающееся» меню —
        // сначала дожидаемся, пока оно исчезнет.
        page.getByRole(AriaRole.MENU).first().waitFor(new Locator.WaitForOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));
        avatarButton().click();
        Locator menu = page.getByRole(AriaRole.MENU).first();
        menu.waitFor();
        return menu;
    }

    @Step("Выйти из админки через меню пользователя")
    public void logout() {
        openUserMenu();
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Logout")).click();
        // Админка переспрашивает: «Log out? Are you sure you want to log out?» — подтверждаем кнопкой в окне.
        Locator confirm = page.getByRole(AriaRole.DIALOG).or(page.getByRole(AriaRole.ALERTDIALOG)).first();
        confirm.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Logout").setExact(true)).click();
        page.waitForURL(url -> url.contains("/sign-in"));
    }

    /**
     * Переключить язык интерфейса.
     *
     * <p>Пункт «Language» находим по положению (первый пункт меню пользователя), а не по подписи: после
     * смены языка он называется уже иначе («Язык», «Til»), а подписи самих языков не переводятся.
     *
     * @param menuItem подпись пункта в подменю языков: {@code "Oʻz"}, {@code "Ru"} или {@code "En"}
     */
    @Step("Переключить язык интерфейса на «{menuItem}»")
    public void switchLanguage(String menuItem) {
        openUserMenu();
        page.getByRole(AriaRole.MENUITEM).first().click();
        Locator item = page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(menuItem).setExact(true));
        item.waitFor();
        item.click();
        // Меню закрывается не всегда само — закрываем явно, чтобы оно не перекрывало страницу следующему шагу.
        if (page.getByRole(AriaRole.MENU).first().isVisible()) {
            page.keyboard().press("Escape");
            page.keyboard().press("Escape");
        }
    }

    /** Текущий язык интерфейса из localStorage: {@code en}, {@code ru} или {@code uz}. */
    public String currentLanguage() {
        Object raw = page.evaluate("() => localStorage.getItem('lang')");
        return raw == null ? "" : raw.toString().replace("\"", "");
    }
}
