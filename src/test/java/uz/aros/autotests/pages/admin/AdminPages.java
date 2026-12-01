package uz.aros.autotests.pages.admin;

import java.util.List;

/**
 * «Карта» админки: все 57 страниц бокового меню в 13 группах — путь, группа, подпись в меню и колонки таблицы.
 *
 * <p>Зачем отдельный список. Большая часть админки — однотипные страницы «таблица + фильтры + кнопка Create».
 * Вместо 57 почти одинаковых Page Object'ов описываем страницы ДАННЫМИ, а работает с ними один общий
 * {@link AdminPage}. Добавилась страница в меню — добавьте сюда строку, и она автоматически попадёт в
 * проверку «все страницы открываются без ошибок» (GEN-003 / GEN-004).
 *
 * <p>Подписи и колонки — на английском языке интерфейса (так описаны кейсы в Excel); сняты со staging
 * 27.11.2026 инструментом {@code tools/AdminCrawl}. Пустой список колонок — на странице нет таблицы
 * до нажатия «Generate»/«Filter» (отчёты) или она устроена иначе (чат, дашборд).
 */
public enum AdminPages {

    DASHBOARD("/", "", "Dashboard"),

    // --- Products actions
    PRODUCT_INCOME("/products-actions/product-income", "Products actions", "Product income",
            "ID", "CREATED DATE", "WAREHOUSE", "Provider", "PRICE", "STATUS", "DELIVERY STATUS", "Post status", "POSTED AT"),
    INSTALL_PRICES("/products-actions/install-prices", "Products actions", "Install prices", "Id", "Created date", "Posted date"),
    INVENTORY("/products-actions/inventory", "Products actions", "Inventory",
            "Id", "Warehouse", "Type", "Created datetime", "Status", "Post date", "File"),
    PRODUCT_TRANSFER("/products-actions/product-transfer", "Products actions", "Product transfer",
            "ID", "TYPE", "CREATED DATETIME", "FROM WAREHOUSE", "TO WAREHOUSE", "PRICE", "SENT DATE", "RECEIVED DATE", "COMMENT", "STATUS"),
    PRODUCT_VARIANT("/products-actions/product-variant", "Products actions", "Product variant",
            "Id", "Product name", "Quantity", "Isnecessary"),
    DISCOUNT("/products-actions/discount", "Products actions", "Discount",
            "Id", "Status", "Title", "Created datetime", "Start date", "End date", "Warehouses"),

    // --- Reports
    REPORT_CLIENT_ORDERS("/reports/client-order-prices", "Reports", "Clients' order"),
    REPORT_PRODUCT_HISTORY("/reports/product-history-v2", "Reports", "Product history"),
    REPORT_MATERIAL("/reports/material-report-v3", "Reports", "Material report"),
    REPORT_PROFIT("/reports/profit-report", "Reports", "Profit report"),
    REPORT_PROFIT_SUMMARY("/reports/profit-summary", "Reports", "Profit report"),
    REPORT_MML("/reports/mml-report-v4", "Reports", "MML report"),
    REPORT_SEASON("/reports/mml-season", "Reports", "Season", "Warehouse", "Current value", "Last change"),
    REPORT_ZAKAS_CYCLE("/reports/zakas-cycle", "Reports", "Order cycle", "Number", "Status", "Opened at", "Window"),
    REPORT_ZAKAS_CYCLE_REPORTS("/reports/zakas-cycle-reports", "Reports", "Order cycle reports"),
    REPORT_DEBTORS("/reports/debtors", "Reports", "Debtors",
            "Id", "User", "Phone number", "Role", "Warehouse", "Status", "Balance", "Wallet", "Point", "Total debt"),
    REPORT_USER_HISTORY("/reports/user-history", "Reports", "User history"),
    REPORT_LOST_PROFIT("/reports/lost-profit-report", "Reports", "Lost profit"),
    REPORT_CASHIER("/reports/cachier-report", "Reports", "Cashier report"),
    REPORT_DISCOUNT("/reports/discount-report", "Reports", "Discount report"),

    // --- Orders
    ORDERS("/orders/orders-list", "Orders", "Orders",
            "Id", "Customer", "Order type", "Warehouse", "Status", "Payment type", "Delivery method", "Total price", "Created date"),
    SALES_WINDOW("/orders/sales-window-list", "Orders", "Sales window",
            "Id", "Customer", "Phone number", "Warehouse", "Initiator", "Total price", "Sent date", "Received date", "Type", "Timer", "Status"),
    RETURN_PRODUCTS("/orders/return-products", "Orders", "Return products",
            "Id", "Name", "Warehouse", "Created datetime", "Total return amount"),

    // --- Billing
    CASHIER("/billing/cachier", "Billing", "Cachier", "Id", "Cashier name", "Warehouse", "Responsible worker"),
    CASHIER_TRANSFER("/billing/cachier-transfer", "Billing", "Cachier transfer",
            "ID", "Sender", "Receiver", "Status", "Items", "Sent at", "Received at", "Canceled at"),
    BALANCE_TRANSFER("/billing/balance", "Billing", "Balance Transfer",
            "ID", "Sender", "Receiver", "Type", "Status", "Sent at", "Completed at"),

    // --- Users
    USERS("/users/user", "Users", "Users", "Id", "Name", "Phone number", "Warehouse", "User Type", "Wallet Status", "Cashback Balance"),
    WORKER_CLIENTS("/users/worker-clients", "Users", "Seller & Client", "Id", "Seller", "Warehouse", "Total clients"),
    CLIENT_ROLES("/users/client-roles", "Users", "Client roles",
            "Name", "Type", "Wallet", "Max debt amount", "Max debt days", "Clients"),
    USER_REQUESTS("/users/users-requests", "Users", "User requests",
            "ID", "User", "Phone number", "Status", "Request type", "Region", "Created datetime", "Respond datetime"),

    // --- Products
    PRODUCTS("/product-list", "", "Products", "Id", "Name", "Variant count", "Model", "Category"),

    // --- Directory
    BRANDS("/directory/brands", "Directory", "Brands", "Id", "Title"),
    MANUFACTURERS("/directory/manufacturers", "Directory", "Manufacturers", "No", "Name", "Variants count"),
    CATEGORIES("/directory/categories", "Directory", "Categories", "Id", "Title", "Subcategories", "Products count"),
    ATTRIBUTES("/directory/attributes", "Directory", "Attributes", "Id", "Name", "Status"),
    MODELS("/directory/models", "Directory", "Model", "ID", "Title", "Brand", "Category", "Products count"),
    DEVICE_MODELS("/directory/device-model", "Directory", "Device model", "Id", "Device Model"),
    PROVIDERS("/directory/providers", "Directory", "Providers", "Id", "Name", "Address", "Created Datetime", "Phone Number"),

    // --- Requests (спецзаказы открываются со страницы «Sales window», отдельного пункта меню у них нет)
    COMPLAINTS("/requests/complaint-and-suggestion", "Requests", "Complaints and suggestions",
            "ID", "Full name", "Phone number", "Created datetime", "Status", "Description"),
    FIND_CHEAPER("/requests/find-cheaper-one", "Requests", "Find cheaper one?",
            "ID", "Full name", "Phone number", "Created datetime", "Status", "Description"),
    WOULD_BUY("/requests/would-buy", "Requests", "Would buy",
            "ID", "Full name", "Phone number", "Product", "Quantity", "Branch", "Created datetime", "Status",
            "Description", "Completed at", "Performer", "Days to close"),
    SPECIAL_ORDERS("/requests/special-orders", "Requests", "Special orders",
            "ID", "Customer", "Request", "Quantity", "Branch", "Created", "Status"),

    // --- Warehouse
    WAREHOUSES("/warehouse/warehouses-list", "Warehouse", "Warehouses", "ID", "Name", "Created Date", "Modified Date", "Status"),
    WAREHOUSE_ORDERING("/warehouse/warehouses-ordering", "Warehouse", "Warehouse ordering",
            "Name", "Created Date", "Phone Number", "Status"),
    WAREHOUSE_WORKERS("/warehouse/warehouse-workers", "Warehouse", "Warehouse workers", "Id", "Worker", "Warehouse", "Role"),
    WAREHOUSE_RATING("/warehouse/warehouse-rating", "Warehouse", "Warehouse Rating",
            "WAREHOUSE ID", "WAREHOUSE", "WORKERS", "PHONE", "Avg. Score", "Orders Rated", "RATING DISTRIBUTION"),
    AUTO_TRANSFER("/warehouse/auto-transfer", "Warehouse", "Auto-transfer",
            "ID", "Name", "Type", "Status", "Cycle", "Run time", "Next run", "Warehouses count"),

    // --- Currency / Banners
    CURRENCY_RATES("/currency-rate", "Currency", "Currency rates", "Period", "Base currency", "Target currency", "Rate", "Created by"),
    BANNERS("/banner", "", "Banners", "Id", "Banner image", "Type", "Status", "Description", "Warehouses"),

    // --- Debt & Wallet
    WALLET("/wallet", "Debt & Wallet", "Wallet", "Name", "Wallet balance", "Phone number", "Status"),
    PAY_DEBT("/debt/pay-debt", "Debt & Wallet", "Pay Debt"),
    DEBT_LIMIT("/debt/debt-limit", "Debt & Wallet", "Debt limit",
            "Id", "Name", "Phone number", "Warehouse", "Role", "Status", "Debt limit", "Debt day"),
    DEBTORS_BY_WAREHOUSE("/wallet/debtors-by-warehouse", "Debt & Wallet", "Debtors by Warehouse"),
    WAREHOUSE_DEBT_LIMITS("/debt/warehouse-debt-limits", "Debt & Wallet", "Branch debt limits",
            "Branch", "Limit", "Current debt", "Remaining", "Occupancy", "Last change"),
    WALLET_TRANSACTIONS("/wallet-transactions", "Debt & Wallet", "Wallet transactions",
            "Transaction ID", "Created date", "User", "Phone number", "Wallet status", "Executor", "Warehouse", "Amount",
            "Balance before", "Balance after", "Transaction type", "Note"),
    POINT_TRANSACTIONS("/cashback-transactions", "Debt & Wallet", "Point transactions",
            "Transaction ID", "Created date", "User", "Phone number", "Executor", "Amount", "Balance (before)",
            "Balance (after)", "Transaction type", "Reason"),

    // --- Messages
    PUSH_NOTIFICATIONS("/messages/push-campaign", "Messages", "Push Notifications",
            "ID", "Title", "Created date", "Sent date", "Navigate", "Warehouse", "User type", "Phone type", "Status"),
    CHAT("/messages/chat", "Messages", "Chat"),

    // --- Permissions
    MODULES("/permissions/modules", "Permissions", "Modules", "Id", "Module name"),
    ROLES("/permissions/roles", "Permissions", "Roles", "Id", "Role name", "Role code"),
    ROLE_PERMISSIONS("/permissions/role-permissions", "Permissions", "Role permissions", "ID", "Created datetime", "Role", "Module"),
    ROLES_AND_PERMISSIONS("/permissions/roles-and-permissions", "Permissions", "Roles & Permissions",
            "Id", "Role name", "Module", "Created datetime");

    /** Путь страницы от корня админки. */
    public final String path;
    /** Группа бокового меню («Orders», «Billing»…); пустая строка — пункт верхнего уровня. */
    public final String group;
    /** Подпись пункта в боковом меню. */
    public final String menuLabel;
    /** Колонки таблицы, которые обязаны быть на странице (пусто — таблицы нет или она появляется после фильтра). */
    public final List<String> columns;

    AdminPages(String path, String group, String menuLabel, String... columns) {
        this.path = path;
        this.group = group;
        this.menuLabel = menuLabel;
        this.columns = List.of(columns);
    }

    /** Спецзаказы — единственная страница из списка, которой нет в боковом меню (на неё ведут ссылки из «Sales window»). */
    public boolean inSidebar() {
        return this != SPECIAL_ORDERS;
    }

    @Override
    public String toString() {
        return (group.isEmpty() ? "" : group + " → ") + menuLabel + " (" + path + ")";
    }
}
