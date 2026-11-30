package uz.aros.autotests.playwrightsupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uz.aros.autotests.config.EnvConfig;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Прямые запросы к API админки — ТОЛЬКО для подготовки тестовых данных и уборки за тестом.
 *
 * <p><b>Зачем, если тесты UI.</b> Сам проверяемый сценарий тест всегда проходит через интерфейс (нажимает кнопки,
 * как человек). Но вокруг сценария есть служебные шаги, которые через интерфейс делать долго или ненадёжно:
 * <ul>
 *   <li>найти номер только что созданного заказа («последний заказ тестового аккаунта с комментарием X»);</li>
 *   <li>убрать за собой: отменить заказ, удалить AUTOTEST-запись — причём даже тогда, когда тест упал на
 *       середине и страница осталась в непонятном состоянии;</li>
 *   <li>прочитать «правду» с сервера для проверки (статус, остаток), не завися от того, как её нарисовал UI.</li>
 * </ul>
 *
 * <p><b>Откуда токен.</b> Отдельно логиниться не нужно: {@link AdminSession} уже вошёл в админку и сохранил сессию
 * в {@code target/auth/admin.json}; админка держит токен в {@code localStorage["user"].access} — его и берём.
 *
 * <p><b>Адрес API</b> — {@code https://staging-api.aros.uz/api/admin/} (так ходит сам фронтенд админки).
 * Можно переопределить переменной {@code ADMIN_API_URL}.
 */
public final class AdminApi {

    private static final Logger log = LoggerFactory.getLogger("QA");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    private AdminApi() {
    }

    /** Ответ сервера: код и тело (JSON; если тело не JSON — строка в {@link JsonElement}). */
    public record Response(int status, JsonElement body) {

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public JsonObject json() {
            return body != null && body.isJsonObject() ? body.getAsJsonObject() : new JsonObject();
        }

        /** Элементы списка: у постраничных ответов они лежат в {@code results}, у простых — это сам массив. */
        public List<JsonObject> results() {
            JsonArray array = body == null ? new JsonArray()
                    : body.isJsonArray() ? body.getAsJsonArray()
                    : json().has("results") && json().get("results").isJsonArray() ? json().getAsJsonArray("results")
                    : new JsonArray();
            List<JsonObject> out = new ArrayList<>();
            array.forEach(e -> {
                if (e.isJsonObject()) out.add(e.getAsJsonObject());
            });
            return out;
        }

        @Override
        public String toString() {
            String text = String.valueOf(body);
            return status + " " + (text.length() > 400 ? text.substring(0, 400) + "…" : text);
        }
    }

    public static String baseUrl() {
        String custom = EnvConfig.optional("ADMIN_API_URL");
        return custom.isBlank() ? "https://staging-api.aros.uz/api/admin/" : (custom.endsWith("/") ? custom : custom + "/");
    }

    public static Response get(String path) {
        return send("GET", path, null);
    }

    public static Response post(String path, Object body) {
        return send("POST", path, body);
    }

    public static Response patch(String path, Object body) {
        return send("PATCH", path, body);
    }

    public static Response delete(String path) {
        return send("DELETE", path, null);
    }

    /** Кодирует значение для адресной строки ({@code ?search=AUTOTEST brand}). */
    public static String q(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Response send(String method, String path, Object body) {
        Response response = sendOnce(method, path, body, token(false));
        if (response.status() == 401) {
            // Токен админки живёт недолго: если прогон длинный, входим заново и повторяем запрос один раз.
            response = sendOnce(method, path, body, token(true));
        }
        return response;
    }

    private static Response sendOnce(String method, String path, Object body, String token) {
        String url = path.startsWith("http") ? path : baseUrl() + (path.startsWith("/") ? path.substring(1) : path);
        String json = body == null ? null : (body instanceof String s ? s : new com.google.gson.Gson().toJson(body));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + token)
                .header("Accept-Language", AdminSession.LANG)
                .header("Content-Type", "application/json")
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        try {
            HttpResponse<String> r = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            JsonElement parsed;
            try {
                parsed = r.body() == null || r.body().isBlank() ? JsonNull.INSTANCE : JsonParser.parseString(r.body());
            } catch (RuntimeException notJson) {
                parsed = new com.google.gson.JsonPrimitive(r.body().length() > 500 ? r.body().substring(0, 500) : r.body());
            }
            if (!method.equals("GET")) {
                log.info("   API {} {} → {}", method, path, r.statusCode());
            }
            return new Response(r.statusCode(), parsed);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("API " + method + " " + url + " недоступен: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Запрос к API прерван", e);
        }
    }

    /** Токен из сохранённой сессии админки; {@code fresh=true} — сначала войти заново. */
    private static synchronized String token(boolean fresh) {
        if (fresh) {
            AdminSession.invalidate();
        }
        Path state = AdminSession.adminState();
        try {
            JsonObject root = JsonParser.parseString(Files.readString(state)).getAsJsonObject();
            for (JsonElement origin : root.getAsJsonArray("origins")) {
                for (JsonElement item : origin.getAsJsonObject().getAsJsonArray("localStorage")) {
                    JsonObject kv = item.getAsJsonObject();
                    if ("user".equals(kv.get("name").getAsString())) {
                        return JsonParser.parseString(kv.get("value").getAsString()).getAsJsonObject().get("access").getAsString();
                    }
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Не удалось прочитать сессию админки " + state + ": " + e.getMessage(), e);
        }
        throw new IllegalStateException("В сессии админки " + state + " нет токена (localStorage[\"user\"].access)");
    }

    // ------------------------------------------------------------------ частые запросы тестов

    /** ID тестового аккаунта (того же, что входит в админку и на витрину). */
    public static long testUserId() {
        JsonObject me = get("users/v2/me/").json();
        if (!me.has("id")) {
            throw new IllegalStateException("users/v2/me/ не вернул id: " + me);
        }
        return me.get("id").getAsLong();
    }

    /** Заказ по ID целиком (как его видит карточка заказа). */
    public static JsonObject order(long orderId) {
        Response r = get("orders/" + orderId + "/");
        if (!r.ok()) {
            throw new IllegalStateException("Не удалось прочитать заказ " + orderId + ": " + r);
        }
        return r.json();
    }

    public static String orderStatus(long orderId) {
        return order(orderId).get("status").getAsString();
    }
}
