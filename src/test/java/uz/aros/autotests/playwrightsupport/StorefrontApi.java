package uz.aros.autotests.playwrightsupport;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import uz.aros.autotests.config.EnvConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Запросы к API ВИТРИНЫ от имени тестового покупателя — для подготовки данных в сквозных тестах «админка ↔ витрина».
 *
 * <p>Как и {@link AdminApi}, этот класс не заменяет проверку интерфейса, а обслуживает её:
 * <ul>
 *   <li>подобрать дешёвый товар, который ЕСТЬ в магазине тестового покупателя (тогда заказ создаётся без
 *       перемещения со склада на склад и не трогает чужие склады);</li>
 *   <li>очистить серверную корзину и положить в неё ровно один нужный товар — сам заказ потом оформляется
 *       через интерфейс витрины (корзина → «Оформить» → «Оформить заказ»);</li>
 *   <li>прочитать остаток товара по складам, чтобы проверить «товар вернулся на склад».</li>
 * </ul>
 *
 * <p><b>Токен.</b> Витрина хранит его в {@code localStorage["user"].token} сессии {@link AuthSession}
 * ({@code target/auth/user.json}) и передаёт в заголовке {@code Authorization: Token …}.
 */
public final class StorefrontApi {

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    private StorefrontApi() {
    }

    public static String baseUrl() {
        String custom = EnvConfig.optional("STOREFRONT_API_URL");
        return custom.isBlank() ? "https://staging-api.aros.uz/api/web/v2/" : (custom.endsWith("/") ? custom : custom + "/");
    }

    public static AdminApi.Response get(String path) {
        return send("GET", path, null);
    }

    public static AdminApi.Response post(String path, Object body) {
        return send("POST", path, body);
    }

    private static AdminApi.Response send(String method, String path, Object body) {
        try {
            return sendOnce(method, path, body);
        } catch (IllegalStateException slow) {
            // Staging иногда отвечает дольше минуты на тяжёлые списки — одна повторная попытка.
            return sendOnce(method, path, body);
        }
    }

    private static AdminApi.Response sendOnce(String method, String path, Object body) {
        String url = path.startsWith("http") ? path : baseUrl() + (path.startsWith("/") ? path.substring(1) : path);
        String json = body == null ? null : new Gson().toJson(body);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Token " + token())
                .header("Accept-Language", EnvConfig.locale())
                .header("Content-Type", "application/json")
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
                .build();
        try {
            HttpResponse<String> r = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            JsonElement parsed;
            try {
                parsed = r.body() == null || r.body().isBlank() ? JsonNull.INSTANCE : JsonParser.parseString(r.body());
            } catch (RuntimeException notJson) {
                parsed = new com.google.gson.JsonPrimitive(r.body().length() > 500 ? r.body().substring(0, 500) : r.body());
            }
            return new AdminApi.Response(r.statusCode(), parsed);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("API витрины " + method + " " + url + " недоступен: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Запрос к API витрины прерван", e);
        }
    }

    private static String token() {
        Path state = AuthSession.userState();
        try {
            JsonObject root = JsonParser.parseString(Files.readString(state)).getAsJsonObject();
            for (JsonElement origin : root.getAsJsonArray("origins")) {
                for (JsonElement item : origin.getAsJsonObject().getAsJsonArray("localStorage")) {
                    JsonObject kv = item.getAsJsonObject();
                    if ("user".equals(kv.get("name").getAsString())) {
                        return JsonParser.parseString(kv.get("value").getAsString()).getAsJsonObject().get("token").getAsString();
                    }
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Не удалось прочитать сессию витрины " + state + ": " + e.getMessage(), e);
        }
        throw new IllegalStateException("В сессии витрины " + state + " нет токена (localStorage[\"user\"].token)");
    }

    // ------------------------------------------------------------------ корзина

    /** Убирает из серверной корзины тестового покупателя ВСЕ товары. */
    public static void clearCart() {
        List<Map<String, Object>> ids = new ArrayList<>();
        for (JsonElement item : get("cart/items/").json().getAsJsonArray("items")) {
            ids.add(Map.of("id", item.getAsJsonObject().getAsJsonObject("product_variant").get("id").getAsLong()));
        }
        if (!ids.isEmpty()) {
            AdminApi.Response r = post("cart/items/bulk-delete/", ids);
            if (!r.ok()) throw new IllegalStateException("Не удалось очистить корзину: " + r);
        }
    }

    /** Кладёт товар (вариант) в корзину. */
    public static void addToCart(long variantId, int quantity) {
        AdminApi.Response r = post("cart/items/add/", List.of(Map.of("product_variant", variantId, "quantity", quantity)));
        if (!r.ok()) throw new IllegalStateException("Не удалось положить вариант " + variantId + " в корзину: " + r);
    }

    // ------------------------------------------------------------------ остатки

    /** Общий остаток варианта по всем складам (столько можно заказать с учётом доставки со складов). */
    public static int totalQuantity(long variantId) {
        JsonArray list = post("products/product-variants/quantities/", Map.of("product_variants", List.of(variantId)))
                .json().getAsJsonArray("quantities");
        return list.isEmpty() ? 0 : list.get(0).getAsJsonObject().get("total_quantity").getAsInt();
    }

    /** Остаток варианта на конкретном складе (так, как его видит витрина). */
    public static int quantityAt(long variantId, long warehouseId) {
        JsonArray list = post("products/product-variants/quantities/", Map.of("product_variants", List.of(variantId)))
                .json().getAsJsonArray("quantities");
        for (JsonElement v : list) {
            for (JsonElement w : v.getAsJsonObject().getAsJsonArray("variation_quantity")) {
                JsonObject wq = w.getAsJsonObject();
                if (wq.getAsJsonObject("warehouse").get("id").getAsLong() == warehouseId) {
                    return wq.get("quantity").getAsInt();
                }
            }
        }
        return 0;
    }

    /**
     * Подбирает самый дешёвый вариант, которого в магазине {@code warehouseId} не меньше {@code minQuantity} штук.
     * Такой заказ собирается прямо в магазине покупателя — без перемещения с других складов.
     */
    public static long cheapVariantInStock(long warehouseId, int minQuantity) {
        return findVariant(warehouseId, minQuantity, false);
    }

    /**
     * Подбирает дешёвый вариант, которого в магазине покупателя НЕТ, но он есть на другом складе: заказ на такой товар
     * создаётся вместе с перемещением (кейсы ORD-006/007).
     */
    public static long cheapVariantOnlyElsewhere(long warehouseId, int minQuantityElsewhere) {
        return findVariant(warehouseId, minQuantityElsewhere, true);
    }

    /** Найденные за прогон товары: подбор — тяжёлый запрос, повторяем его, только если остатка перестало хватать. */
    private static final Map<String, Long> PICKED = new java.util.concurrent.ConcurrentHashMap<>();

    private static long findVariant(long warehouseId, int minQuantity, boolean elsewhere) {
        String key = warehouseId + "/" + minQuantity + "/" + elsewhere;
        Long cached = PICKED.get(key);
        if (cached != null) {
            int here = quantityAt(cached, warehouseId);
            if (elsewhere ? here == 0 : here >= minQuantity) return cached;
        }
        long found = searchVariant(warehouseId, minQuantity, elsewhere);
        PICKED.put(key, found);
        return found;
    }

    private static long searchVariant(long warehouseId, int minQuantity, boolean elsewhere) {
        List<JsonObject> variants = new ArrayList<>(get("products/product-variants/?page_size=150&ordering=price").results());
        // Сортируем сами: параметр ordering сервер витрины не всегда учитывает. Дешёвый товар — меньше сумма возврата/отмены.
        variants.removeIf(v -> !v.has("price") || v.get("price").isJsonNull() || v.get("price").getAsDouble() <= 0);
        variants.sort(java.util.Comparator.comparingDouble(v -> v.get("price").getAsDouble()));
        List<Long> ids = variants.stream().map(v -> v.get("id").getAsLong()).toList();
        JsonArray quantities = post("products/product-variants/quantities/", Map.of("product_variants", ids))
                .json().getAsJsonArray("quantities");
        // Сервер отдаёт остатки не в том порядке, в каком мы спросили, — раскладываем их по id и идём от дешёвых к дорогим.
        Map<Long, JsonObject> byId = new java.util.HashMap<>();
        quantities.forEach(v -> byId.put(v.getAsJsonObject().get("product_variant_id").getAsLong(), v.getAsJsonObject()));
        for (long id : ids) {
            JsonObject variant = byId.get(id);
            if (variant == null) continue;
            int here = 0, other = 0;
            for (JsonElement w : variant.getAsJsonArray("variation_quantity")) {
                JsonObject wq = w.getAsJsonObject();
                if (wq.getAsJsonObject("warehouse").get("id").getAsLong() == warehouseId) here = wq.get("quantity").getAsInt();
                else other = Math.max(other, wq.get("quantity").getAsInt());
            }
            boolean fits = elsewhere ? (here == 0 && other >= minQuantity) : here >= minQuantity;
            if (fits) {
                return variant.get("product_variant_id").getAsLong();
            }
        }
        throw new IllegalStateException("На витрине не нашлось подходящего товара (склад " + warehouseId
                + (elsewhere ? ", нужен товар только на других складах" : ", нужно ≥ " + minQuantity + " шт") + ")");
    }
}
