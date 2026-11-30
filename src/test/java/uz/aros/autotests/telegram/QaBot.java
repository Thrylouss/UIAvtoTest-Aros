package uz.aros.autotests.telegram;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uz.aros.autotests.config.EnvConfig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Telegram-бот для запуска автотестов командами из чата.
 *
 * <p>Запуск (в отдельном терминале, пока он открыт — бот работает):
 * <pre>mvn test-compile exec:java@telegram-bot</pre>
 *
 * <p>Как это устроено: бот в цикле спрашивает у Telegram новые сообщения (long polling). Получив команду,
 * например {@code /smoke}, он запускает в этой же папке {@code mvn test -Dgroups=smoke} как обычный процесс.
 * Сам отчёт после прогона отправляет не бот, а слушатель {@code QaRunListener} внутри тестов — бот лишь
 * сообщает о старте/конце и присылает хвост лога, если сборка упала до тестов (например, ошибка компиляции).
 *
 * <p>Безопасность: команды принимаются только из чатов, перечисленных в {@code TELEGRAM_CHAT_ID}.
 */
public final class QaBot {

    private static final Logger log = LoggerFactory.getLogger("QA");
    private static final Path REPORT_HTML = Path.of("target", "qa-report", "report.html");
    private static final Path LAST_TXT = Path.of("target", "qa-report", "last-run.txt");

    private final TelegramClient tg;
    private final List<String> allowedChats;
    private final AtomicReference<Process> running = new AtomicReference<>();
    private final Deque<String> tail = new ArrayDeque<>();
    private volatile String currentLabel = "";
    private volatile long runStartedAt;

    private QaBot(TelegramClient tg, List<String> allowedChats) {
        this.tg = tg;
        this.allowedChats = allowedChats;
    }

    public static void main(String[] args) throws Exception {
        String token = EnvConfig.telegramToken();
        List<String> chats = EnvConfig.telegramChatIds();
        if (token.isBlank() || chats.isEmpty()) {
            System.err.println("""
                    Бот не настроен. Добавьте в файл .env две строки:
                      TELEGRAM_BOT_TOKEN=123456:ABC...   (токен от @BotFather)
                      TELEGRAM_CHAT_ID=123456789         (ваш chat id; узнать: напишите боту /start и откройте
                                                          https://api.telegram.org/bot<токен>/getUpdates)
                    Подробно — в README, раздел «Telegram-бот».""");
            System.exit(1);
        }
        new QaBot(new TelegramClient(token), chats).loop();
    }

    private void loop() throws InterruptedException {
        log.info("🤖 Бот запущен. Разрешённые чаты: {}. Остановить — Ctrl+C.", allowedChats);
        for (String chat : allowedChats) {
            tg.sendMessage(chat, "🤖 <b>Aros QA-бот запущен.</b>\nНапишите /help, чтобы увидеть команды.");
        }
        long offset = 0;
        while (true) {
            try {
                JsonArray updates = tg.getUpdates(offset);
                for (JsonElement el : updates) {
                    JsonObject u = el.getAsJsonObject();
                    offset = u.get("update_id").getAsLong() + 1;
                    if (u.has("message")) handle(u.getAsJsonObject("message"));
                }
            } catch (IOException e) {
                log.warn("Ошибка связи с Telegram: {} — повтор через 5 с", e.getMessage());
                Thread.sleep(5000);
            }
        }
    }

    private void handle(JsonObject msg) {
        if (!msg.has("text")) return;
        String chat = msg.getAsJsonObject("chat").get("id").getAsString();
        String text = msg.get("text").getAsString().trim();
        String who = msg.has("from") && msg.getAsJsonObject("from").has("username")
                ? "@" + msg.getAsJsonObject("from").get("username").getAsString()
                : (msg.has("from") ? msg.getAsJsonObject("from").get("first_name").getAsString() : "?");

        if (!allowedChats.contains(chat)) {
            log.warn("Игнорирую сообщение из чужого чата {} ({}): {}", chat, who, text);
            tg.sendMessage(chat, "⛔ Этот чат не в списке разрешённых (TELEGRAM_CHAT_ID).");
            return;
        }
        log.info("📩 {} → {}", who, text);

        String[] parts = text.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(Locale.ROOT).replaceAll("@.*$", "");
        String arg = parts.length > 1 ? parts[1].trim() : "";
        Options opt = Options.parse(arg);
        String label = cmd + (arg.isBlank() ? "" : " " + arg);

        switch (cmd) {
            case "/start", "/help" -> tg.sendMessage(chat, HELP);
            case "/smoke", "/p1", "/p2", "/safe", "/regress", "/defects", "/all" ->
                    start(chat, who, label, opt.scoped(PRESETS.get(cmd.substring(1))), opt);
            // /site и /admin — тот же набор, но только на одном сайте; первым словом можно выбрать набор:
            // /admin smoke watch → смоук админки с открытым браузером
            case "/site", "/admin" -> {
                Options one = opt.withScope(cmd.substring(1));
                String preset = one.rest.isEmpty() ? "regress" : one.rest.get(0).toLowerCase(Locale.ROOT);
                if (!PRESETS.containsKey(preset)) {
                    tg.sendMessage(chat, "Не знаю набор «" + esc(preset) + "». Можно: <code>" + String.join(" ", PRESETS.keySet()) + "</code>");
                } else {
                    start(chat, who, label, one.scoped(PRESETS.get(preset)), one);
                }
            }
            case "/module" -> {
                if (opt.rest.isEmpty()) tg.sendMessage(chat, "Укажите модуль: <code>/module cart</code>\nМодули: " + MODULES);
                else start(chat, who, label, opt.scoped(opt.rest.stream().map(String::toLowerCase).collect(Collectors.joining(" | "))), opt);
            }
            case "/id" -> {
                if (opt.rest.isEmpty()) tg.sendMessage(chat, "Укажите ID кейсов: <code>/id AUTH-001 CART-006</code>");
                else start(chat, who, label, opt.scoped(opt.rest.stream().map(String::toUpperCase).collect(Collectors.joining(" | "))), opt);
            }
            case "/run" -> {
                // В /run выражение пишется целиком (сайт — тегом: «P1 &amp; admin»), убираем только слово watch
                String expression = Options.stripWatch(arg);
                if (expression.isBlank()) tg.sendMessage(chat, "Формат: <code>/run P1 &amp; cart</code> (выражение JUnit-тегов)");
                else start(chat, who, label, expression, new Options("", opt.watch, List.of()));
            }
            case "/status" -> status(chat);
            case "/stop" -> stop(chat);
            case "/last" -> last(chat);
            default -> tg.sendMessage(chat, "Не понял команду. /help — список команд.");
        }
    }

    /** Готовые наборы тестов (выражения JUnit-тегов); пустая строка — все тесты. */
    private static final java.util.Map<String, String> PRESETS = new java.util.LinkedHashMap<>();

    static {
        PRESETS.put("smoke", "smoke");
        PRESETS.put("p1", "P1");
        PRESETS.put("p2", "P2");
        PRESETS.put("safe", "!creates-order");
        PRESETS.put("regress", "!creates-order & !known-defect");
        PRESETS.put("defects", "known-defect");
        PRESETS.put("all", "");
    }

    /**
     * Слова-опции, которые можно дописать к любой команде:
     * <ul>
     *   <li>{@code site} / {@code admin} — запустить только сайт для клиентов или только админку
     *       (без них — оба сайта сразу);</li>
     *   <li>{@code watch} — визуальный режим: браузер открыт с самого начала, действия замедлены.</li>
     * </ul>
     * Остальные слова ({@code rest}) — аргументы самой команды: модули, ID кейсов, имя набора.
     */
    record Options(String scope, boolean watch, List<String> rest) {

        private static final java.util.Set<String> SITE = java.util.Set.of("site", "sayt", "client", "klient", "vitrina", "storefront", "сайт", "витрина");
        private static final java.util.Set<String> ADMIN = java.util.Set.of("admin", "dashboard", "adminka", "админка");
        private static final java.util.Set<String> WATCH = java.util.Set.of("watch", "show", "visual", "vizual", "slow", "sekin", "смотреть", "показать");

        static Options parse(String arg) {
            String scope = "";
            boolean watch = false;
            List<String> rest = new ArrayList<>();
            for (String word : arg.split("[,\\s]+")) {
                String w = word.toLowerCase(Locale.ROOT);
                if (w.isBlank()) continue;
                if (SITE.contains(w)) scope = "site";
                else if (ADMIN.contains(w)) scope = "admin";
                else if (WATCH.contains(w)) watch = true;
                else rest.add(word);
            }
            return new Options(scope, watch, rest);
        }

        static String stripWatch(String arg) {
            return Arrays.stream(arg.split("\\s+")).filter(w -> !WATCH.contains(w.toLowerCase(Locale.ROOT)))
                    .collect(Collectors.joining(" ")).trim();
        }

        Options withScope(String newScope) {
            return new Options(newScope, watch, rest);
        }

        /** Добавляет к выражению тегов ограничение по сайту: админ-тесты помечены тегом admin (см. AdminUiTest). */
        String scoped(String groups) {
            if (scope.isBlank()) return groups;
            String site = scope.equals("admin") ? "admin" : "!admin";
            return groups.isBlank() ? site : "(" + groups + ") & " + site;
        }

        String scopeTitle() {
            return switch (scope) {
                case "admin" -> "админка";
                case "site" -> "сайт для клиентов";
                default -> "сайт + админка";
            };
        }
    }

    // ---------------------------------------------------------------- запуск

    private synchronized void start(String chat, String who, String label, String groups, Options opt) {
        if (running.get() != null && running.get().isAlive()) {
            tg.sendMessage(chat, "⏳ Уже идёт прогон <code>" + esc(currentLabel) + "</code>. Дождитесь конца или /stop.");
            return;
        }
        List<String> cmd = new ArrayList<>(List.of("mvn", "-B", "test"));
        if (!groups.isBlank()) cmd.add("-Dgroups=" + groups);
        String shown = groups.isBlank() ? "все тесты" : groups;
        String watchNote = opt.watch()
                ? "\n👀 Визуальный режим: окно браузера откроется на компьютере, где запущен бот; каждое действие замедлено на "
                + (long) EnvConfig.slowMoMsForWatch() + " мс."
                : "";
        tg.sendMessage(chat, "▶️ <b>Запускаю прогон</b>\nСайт: " + opt.scopeTitle() + "\nСелектор: <code>" + esc(shown) + "</code>\nИнициатор: " + esc(who)
                + watchNote + "\nОтчёт придёт сюда, когда закончится.");
        currentLabel = label;
        runStartedAt = System.currentTimeMillis();
        long htmlBefore = lastModified(REPORT_HTML);

        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().put("QA_RUN_LABEL", label);
        pb.environment().put("QA_TRIGGERED_BY", who);
        // по умолчанию с бота запускаем без окна браузера; со словом watch — с окном и замедлением
        pb.environment().put("HEADLESS", opt.watch() ? "false" : "true");
        pb.environment().put("WATCH", opt.watch() ? "true" : "false");
        try {
            Process p = pb.start();
            running.set(p);
            synchronized (tail) {
                tail.clear();
            }
            Thread t = new Thread(() -> pump(p, chat, htmlBefore), "run-pump");
            t.setDaemon(true);
            t.start();
        } catch (IOException e) {
            tg.sendMessage(chat, "❌ Не удалось запустить Maven: <code>" + esc(e.getMessage()) + "</code>");
        }
    }

    /** Читает вывод Maven: печатает в консоль бота и запоминает хвост; по завершении сообщает итог. */
    private void pump(Process p, String chat, long htmlBefore) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                System.out.println(line);
                synchronized (tail) {
                    tail.addLast(line);
                    if (tail.size() > 40) tail.removeFirst();
                }
            }
            int code = p.waitFor();
            boolean reportFresh = lastModified(REPORT_HTML) > htmlBefore;
            long secs = (System.currentTimeMillis() - runStartedAt) / 1000;
            if (!reportFresh) {
                // тесты не дошли до отчёта: упала сборка/компиляция либо ни один тест не подошёл под селектор
                String tailText;
                synchronized (tail) {
                    tailText = String.join("\n", tail.stream().filter(l -> !l.isBlank()).skip(Math.max(0, tail.size() - 18)).toList());
                }
                tg.sendMessage(chat, "⚠️ Прогон завершился (код " + code + ", " + secs + " с), но отчёта нет — тесты не запускались.\n"
                        + "Возможно, сборка упала или под селектор не подошёл ни один тест.\n<pre>" + esc(cut(tailText, 2800)) + "</pre>");
            } else if (code != 0) {
                tg.sendMessage(chat, "ℹ️ Maven завершился с кодом " + code + " (в отчёте выше — упавшие тесты).");
            }
        } catch (Exception e) {
            tg.sendMessage(chat, "❌ Ошибка при ожидании прогона: <code>" + esc(String.valueOf(e)) + "</code>");
        } finally {
            running.set(null);
        }
    }

    private void status(String chat) {
        Process p = running.get();
        if (p != null && p.isAlive()) {
            long secs = (System.currentTimeMillis() - runStartedAt) / 1000;
            String last;
            synchronized (tail) {
                last = tail.isEmpty() ? "" : tail.peekLast();
            }
            tg.sendMessage(chat, "⏳ Идёт прогон <code>" + esc(currentLabel) + "</code> уже " + secs + " с.\nПоследняя строка лога:\n<code>"
                    + esc(cut(last, 300)) + "</code>");
        } else {
            tg.sendMessage(chat, "💤 Сейчас ничего не запущено. /last — последний отчёт, /help — команды.");
        }
    }

    private void stop(String chat) {
        Process p = running.get();
        if (p == null || !p.isAlive()) {
            tg.sendMessage(chat, "Нечего останавливать — прогон не идёт.");
            return;
        }
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
        tg.sendMessage(chat, "🛑 Прогон остановлен.");
    }

    private void last(String chat) {
        if (!Files.exists(LAST_TXT)) {
            tg.sendMessage(chat, "Отчётов пока нет — запустите прогон.");
            return;
        }
        tg.sendMessage(chat, "📋 Последний отчёт — см. файл ниже.");
        if (Files.exists(REPORT_HTML)) tg.sendDocument(chat, REPORT_HTML, "📄 Последний прогон");
    }

    private static long lastModified(Path p) {
        try {
            return Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    private static String cut(String s, int max) {
        return s.length() > max ? "…" + s.substring(s.length() - max) : s;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static final String MODULES = "<code>auth header home catalog models search product favorites cart checkout orders profile points wallet notifications requests special master l10n mobile general</code>";

    private static final String HELP = """
            🤖 <b>Aros QA-бот</b>

            <b>Запуск</b> (по умолчанию — сайт для клиентов и админка вместе)
            /smoke — быстрая проверка ключевых сценариев
            /p1 — все тесты приоритета P1
            /p2 — тесты приоритета P2
            /safe — всё, кроме тестов, создающих заказы
            /regress — регресс: без заказов и без проверок «известных дефектов»
            /defects — только проверки известных дефектов (они падают, пока дефект не исправят)
            /all — абсолютно все тесты (включая создание заказов)
            /module cart — один модуль (можно несколько: <code>/module cart auth</code>)
            /id AUTH-001 CART-006 — конкретные тест-кейсы
            /run P1 &amp; cart — своё выражение из тегов (админка — тег <code>admin</code>)

            <b>Какой сайт</b> — допишите слово к любой команде:
            <code>site</code> — только сайт для клиентов, <code>admin</code> — только админка
            /site, /admin — регресс одного сайта; можно выбрать набор: <code>/admin smoke</code>

            <b>Посмотреть глазами</b> — допишите <code>watch</code>:
            <code>/smoke admin watch</code> — браузер откроется с самого начала, действия замедлены,
            курсор и клики подсвечены, сверху видно название теста.
            Окно открывается на компьютере, где запущен бот.

            <b>Управление</b>
            /status — что сейчас идёт
            /stop — остановить прогон
            /last — прислать последний HTML-отчёт

            Модули: """ + MODULES;
}
