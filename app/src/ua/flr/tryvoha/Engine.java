package ua.flr.tryvoha;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Опитує джерела, тримає стан і показує сповіщення. Живе, поки живе служба Watch. */
final class Engine {
    static final String[] CH = {Core.PVO, Core.ALERTS, Core.MONITOR};
    static final String[] CH_NAMES = {"Повітряні Сили", "Дніпро Alerts", "Дніпро Головний"};
    private static final long LOST = 3 * Core.MIN;

    private static final TreeMap<String, Core.Event> events = new TreeMap<>();
    private static final long[] last = new long[3], postAt = new long[3], ok = new long[6], off = new long[3];
    private static final String[] err = new String[6];
    private static final Official[] official = new Official[3];
    private static long started, checked;
    private static int shade, gen;
    private static final Core.Clear clear = new Core.Clear();
    /** Текст останнього відомого поста: поки він той самий, розбирати нема чого. */
    private static final String[] lastText = new String[3];
    /** Попередні відповіді офіційних джерел, щоб питати «чи змінилось». */
    private static final Reply[] tags = new Reply[3];
    /** Коли джерело можна питати знову (elapsedRealtime). Klymenko оновлює файл раз на хвилину, а в alerts.in.ua стеля 12 запитів на хвилину. */
    private static final long[] next = new long[6], EVERY = {0, 0, 0, 0, 25_000, 10_000};
    private static long beatAt;
    private static boolean made;
    private static String sig = "", shown = "";
    private static long shadeId, shadeAt;
    private static Core.Now cur = new Core.Now();
    private static ExecutorService pool;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tryvoha", Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    static Set<String> mine(Context c) { return new HashSet<>(prefs(c).getStringSet("mine", Core.DEFAULT_MINE)); }
    private static String token(Context c) { return prefs(c).getString("token", ""); }

    /** Новий токен: спитати alerts.in.ua одразу. */
    static void token() { next[5] = 0; }

    static synchronized void reset() { gen++; events.clear(); for (int i = 0; i < 3; i++) last[i] = 0; }

    // ---- Завантаження ----

    private static final class Reply { String body, token, etag, stamp; long modified, at; }

    /**
     * @param old попередня відповідь: якщо відтоді нічого не змінилось, повертаємо її саму
     * Зʼєднання навмисно не закриваємо після вдалої відповіді: нове щоразу коштує пару десятків пакетів і шифрування з нуля.
     */
    private static Reply get(String url, String token, Reply old) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Tryvoha/1");
        if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
        // Раз на 10 хвилин усе одно беремо повністю, про всяк випадок.
        long up = SystemClock.elapsedRealtime();
        boolean ask = old != null && up - old.at < 10 * Core.MIN && String.valueOf(token).equals(String.valueOf(old.token)) && (old.etag != null || old.stamp != null);
        if (ask && old.etag != null) h.setRequestProperty("If-None-Match", old.etag);
        if (ask && old.stamp != null) h.setRequestProperty("If-Modified-Since", old.stamp);
        boolean done = false;
        try {
            int code = h.getResponseCode();
            if (code == 304 && ask) { h.getInputStream().close(); done = true; return old; }
            if (code != 200) throw new IOException("відповідь " + code);
            Reply r = new Reply();
            r.token = token; r.at = up; r.modified = h.getLastModified(); r.etag = h.getHeaderField("ETag");
            // Час у заголовку з точністю до секунди. Якщо файл змінився щойно, він може змінитися ще раз у ту саму секунду,
            // і «нічого не змінилось» було б неправдою. Такій мітці не віримо.
            if (r.modified > 0 && h.getDate() - r.modified >= 5_000) r.stamp = h.getHeaderField("Last-Modified");
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) >= 0; ) o.write(buf, 0, n);
                r.body = o.toString("UTF-8");
            }
            done = true;
            return r;
        } finally { if (!done) h.disconnect(); }
    }

    private static void channel(int i, Set<String> mine, int g) throws Exception {
        long from;
        synchronized (Engine.class) { from = last[i]; }
        String base = "https://t.me/s/" + CH[i];
        // Останній відомий пост перечитуємо щоразу: якщо він прийшов, стрічка справді жива.
        List<Core.Post> posts = from == 0 ? Collections.<Core.Post>emptyList() : Core.posts(get(base + "?after=" + (from - 1), null, null).body);
        boolean whole = posts.isEmpty();
        if (whole) posts = Core.posts(get(base, null, null).body);
        if (posts.isEmpty()) throw new IOException("порожня стрічка");
        long now = System.currentTimeMillis();
        synchronized (Engine.class) {
            if (g != gen) return; // поки вантажили, змінився набір місць: наступне коло перечитає все
            // Канал видалив останній пост: відлічуємо від того, що лишився, інакше щоразу тягнули б усю сторінку.
            if (whole) last[i] = 0;
            for (Core.Post p : posts) {
                boolean same = !whole && p.id == from && p.text.equals(lastText[i]);
                if (p.id >= last[i]) { last[i] = p.id; lastText[i] = p.text; }
                postAt[i] = Math.max(postAt[i], p.at);
                if (same) continue;
                if (CH[i].equals(Core.ALERTS) && p.id >= shadeId) {
                    int k = Core.colour(p.text);
                    if (k != 0 || p.id == shadeId) { shade = k; shadeId = p.id; shadeAt = p.at; }
                }
                String key = CH[i] + ":" + p.id;
                Core.Event e = now - p.at > 180 * Core.MIN ? null : Core.parse(CH[i], p, mine);
                if (e == null) events.remove(key); else events.put(key, e);
            }
            ok[i] = now; err[i] = null;
        }
    }

    private static void source(int i, String token) throws Exception {
        Reply old = tags[i], r = get(Official.URLS[i], i == 2 ? token : null, old);
        long now = System.currentTimeMillis();
        Official o;
        if (r == old) { o = official[i]; o.check(i, now); } else o = Official.parse(i, r.body, r.modified, now);
        r.body = null;
        tags[i] = r;
        synchronized (Engine.class) { official[i] = o; off[i] = now; ok[3 + i] = now; err[3 + i] = null; }
    }

    /** Кінець тихої години або 0. */
    static long hush(Context c, long now) {
        SharedPreferences p = prefs(c);
        return Core.hushEnd(now, p.getLong("hush", 0), p.getBoolean("hushDaily", false), p.getInt("hushFrom", 780), p.getInt("hushTo", 900), p.getLong("hushSkip", 0), ZoneId.systemDefault());
    }

    /** До якого часу замучено все або 0. */
    static long mute(Context c, long now) { long t = prefs(c).getLong("mute", 0); return t > now ? t : 0; }

    /** Кнопка «Замутити»: обриває звук, що лунає, і глушить усе, балістику теж. */
    static synchronized void setMute(Context c, boolean on) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = prefs(c).edit().putLong("mute", on ? Core.muteEnd(now, ZoneId.systemDefault()) : 0);
        if (!on) e.putBoolean("held", false).putBoolean("heldFast", false); // увімкнув сам, тож знає, що відбувається
        e.commit();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (on) for (int id : new int[]{LOUD, CITY, LOST_LOUD}) nm.cancel(id);
        if (enabled(c) && started > 0) nm.notify(STATE, state(c));
        Watch.kick();
    }

    /** Канал пише «червоний», а офіційно ще ні. Час поста або 0. */
    private static long shaded(Context c, Official o, long now) {
        return shade == 1 && now - shadeAt < 20 * Core.MIN && shadeAt >= prefs(c).getLong("clear", 0) - 2 * Core.MIN && (o == null || !o.level.equals("red")) ? shadeAt : 0;
    }

    private static void one(int n, Set<String> mine, String token, int g) throws Exception { if (n < 3) channel(n, mine, g); else source(n - 3, token); }

    /** Одне коло опитування. Повертає паузу до наступного. */
    static long round(Context c) {
        if (started == 0) started = System.currentTimeMillis();
        if (pool == null) pool = Executors.newFixedThreadPool(6);
        final int g;
        synchronized (Engine.class) { g = gen; }
        Set<String> mine = mine(c);
        String token = token(c);
        List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
        long up = SystemClock.elapsedRealtime();
        for (int i = 0; i < 6; i++) {
            if (i == 5 && token.isEmpty() || up < next[i]) continue;
            next[i] = up + EVERY[i];
            final int n = i;
            jobs.add(pool.submit(() -> {
                try {
                    try { one(n, mine, token, g); }
                    catch (SocketException | SocketTimeoutException | EOFException e) { one(n, mine, token, g); } // старе зʼєднання могло вмерти: пробуємо ще раз
                } catch (Throwable e) {
                    if (n == 5 && "відповідь 429".equals(e.getMessage())) next[n] = SystemClock.elapsedRealtime() + Core.MIN;
                    Log.w("tryvoha", "джерело " + n, e);
                    synchronized (Engine.class) { err[n] = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
                }
            }));
        }
        long end = System.currentTimeMillis() + 20_000;
        for (java.util.concurrent.Future<?> f : jobs)
            try { f.get(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (Exception e) { f.cancel(true); }
        return decide(c);
    }

    // ---- Рішення ----

    private static boolean fresh(int i) { return official[i] != null && System.currentTimeMillis() - off[i] < LOST; }

    /** Офіційний стан: тривога, якщо так каже хоч одне живе джерело. null, якщо живих немає. */
    private static Official merged() {
        Official m = null;
        for (int i = 0; i < 3; i++) {
            if (!fresh(i)) continue;
            Official o = official[i];
            if (m == null) m = new Official();
            if (!o.active) continue;
            m.active = true;
            if (m.level.isEmpty() || o.level.equals("red")) m.level = o.level;
            if (o.since > 0 && (m.since == 0 || o.since < m.since)) m.since = o.since;
        }
        return m;
    }

    /** Що саме мовчить понад три хвилини. Порожньо, якщо все гаразд. */
    private static String lost(long now) {
        long tg = Math.max(started, Math.max(ok[0], Math.max(ok[1], ok[2])));
        long of = Math.max(started, Math.max(ok[3], Math.max(ok[4], ok[5])));
        boolean a = now - tg > LOST, b = now - of > LOST;
        return a && b ? "жодне джерело не відповідає з " + hm(Math.max(tg, of)) : a ? "канали не відповідають з " + hm(tg)
                : b ? "офіційні дані не приходять з " + hm(of) : "";
    }

    private static synchronized long decide(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor ed = p.edit();
        for (java.util.Iterator<Core.Event> it = events.values().iterator(); it.hasNext(); ) if (now - it.next().at > 180 * Core.MIN) it.remove();

        Core.Bell bell = new Core.Bell();
        bell.rang = p.getLong("rang", 0); bell.seen = p.getLong("seen", 0);
        bell.fastSeen = p.getLong("fastSeen", 0); bell.city = p.getLong("city", 0);
        bell.fastCity = p.getLong("fastCity", 0);

        Official o = merged();
        long saved = p.getLong("beat", 0), beat = Math.max(saved, beatAt);
        boolean was = p.getBoolean("offOn", false), wasRed = p.getBoolean("offRed", false), red = false, over = false;
        if (o != null && o.active) {
            clear.alert();
            red = o.level.equals("red");
            ed.putBoolean("offOn", true).putBoolean("offRed", red);
        } else if (o != null && was && clear.calm(now)) {
            over = true;
            ed.putBoolean("offOn", false).putBoolean("offRed", false).putLong("clear", now);
            show(c, CLEAR, "Відбій у Дніпровському районі", "За офіційними даними, " + hm(now) + ".", now);
        }
        boolean alert = o != null && (o.active || was && !over);
        String log = p.getString("quiet", "");
        // Перший запуск після оновлення: час останнього відбою вже відомий.
        if (log.isEmpty() && p.getLong("clear", 0) > 0 && !was) { long t = p.getLong("clear", 0); log = (t - 1000) + ":1;" + t + ":0;"; beat = now; }
        Quiet q = new Quiet(log);
        if (o != null) {
            q.add(alert && o.since > 0 ? Math.min(now, Math.max(o.since, now - 5 * Core.MIN)) : now, alert ? Quiet.ALERT : Quiet.CALM, beat, now);
            beatAt = now;
            ed.putString("quiet", q.toString());
            if (now - saved > 50_000 || now < saved) ed.putLong("beat", now); // не смикаємо памʼять телефона щокола
        }
        ed.apply();
        summary(c, p, q, now);

        cur = Core.now(new ArrayList<>(events.values()), now, p.getLong("clear", 0));
        boolean mute = mute(c, now) > 0, quiet = mute || hush(c, now) > 0;
        bell.mute = mute;
        bell.hush = quiet;
        // Екран показує все, а дзвонимо тільки про те, що стосується людини.
        Core.Now call = Core.now(Core.audible(new ArrayList<>(events.values()), p.getBoolean("restQuiet", false)), now, p.getLong("clear", 0));
        int ring = bell.ring(call, now);
        boolean held = p.getBoolean("held", false), heldFast = p.getBoolean("heldFast", false), redNow = red && !wasRed;
        if (ring > 0) {
            Core.Event e = bell.hit;
            show(c, ring == Core.NEAR ? LOUD : CITY, title(e), bell.who + ", останній пост о " + hm(e.at), e.at);
        } else if (!mute && heldFast && cur.fast != null) {
            // Поки було замучено, прилетіла загроза балістики, і вона ще триває.
            bell.rang = now;
            show(c, cur.fast.level == Core.NEAR ? LOUD : CITY, title(cur.fast), "Звук знову ввімкнено, загроза триває. " + cap(Core.times(cur.fastSources)) + ", останній пост о " + hm(cur.fast.at), cur.fast.at);
        } else if (!bell.hush && held && call.top != null && !call.top.fast() && call.level >= Core.CITY) {
            // Тиха година скінчилась, а загроза ні: тепер дзвонимо.
            bell.rang = now;
            show(c, call.level == Core.NEAR ? LOUD : CITY, title(call.top), "Тиша скінчилась, загроза триває. " + cap(Core.who(call)) + ", останній пост о " + hm(call.top.at), call.top.at);
        } else if (!bell.hush && (redNow || held && red)) {
            bell.rang = now;
            show(c, CITY, "Червоний рівень у Дніпровському районі", "Офіційно." + (cur.top == null ? "" : " У каналах: " + title(cur.top) + "."), now);
        }
        if (bell.hush && (bell.held != null || bell.heldFast != null || redNow)) {
            if (bell.heldFast != null) heldFast = true;
            if (bell.held != null || redNow) held = true;
            Core.Event e = bell.heldFast != null ? bell.heldFast : bell.held;
            show(c, HELD, e == null ? "Червоний рівень у Дніпровському районі" : title(e), (e == null ? "Офіційно" : cap(e == bell.heldFast ? Core.times(call.fastSources) : Core.who(call)) + ", останній пост о " + hm(e.at))
                    + (mute ? "." : ". Тиха година до " + hm(hush(c, now)) + "."), e == null ? now : e.at);
        } else if (!bell.hush && (held || heldFast)) { held = false; c.getSystemService(NotificationManager.class).cancel(HELD); }
        if (!mute) heldFast = false;
        p.edit().putBoolean("held", held).putBoolean("heldFast", heldFast).putLong("rang", bell.rang).putLong("seen", bell.seen).putLong("fastSeen", bell.fastSeen).putLong("city", bell.city).putLong("fastCity", bell.fastCity).apply();

        String lost = lost(now);
        // Звʼязок зник, поки було замучено: коли звук повернеться, скажемо ще раз.
        boolean said = p.getBoolean("lostSaid", false) && !(!mute && p.getBoolean("lostMuted", false));
        if (!lost.isEmpty() && !said) {
            // Уночі в тиші не будимо через роутер, але під час тривоги мовчати не можна.
            show(c, !mute && (was || cur.level >= Core.CITY) ? LOST_LOUD : LOST_QUIET, "ЗВʼЯЗОК УТРАЧЕНО", cap(lost) + ". Покладайся на сирену.", now);
            p.edit().putBoolean("lostSaid", true).putBoolean("lostMuted", mute).apply();
        } else if (lost.isEmpty() && p.getBoolean("lostSaid", false)) {
            c.getSystemService(NotificationManager.class).cancel(LOST_LOUD);
            c.getSystemService(NotificationManager.class).cancel(LOST_QUIET);
            p.edit().putBoolean("lostSaid", false).putBoolean("lostMuted", false).apply();
        }
        if (started == 0 || !enabled(c)) return 60_000; // службу вимкнули посеред кола
        checked = now;
        Notification n = state(c);
        if (!sig.equals(shown)) { c.getSystemService(NotificationManager.class).notify(STATE, n); shown = sig; }
        return (o != null && o.active) || was || cur.level > 0 ? 15_000 : 60_000;
    }

    private static long midnight(long t, int days) {
        return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** Підсумок дня о 23:55. Якщо телефон тоді спав, покажемо вчорашній, щойно зможемо. */
    private static void summary(Context c, SharedPreferences p, Quiet q, long now) {
        long today = midnight(now, 0), sent = p.getLong("summary", 0);
        boolean late = now >= midnight(now, 1) - 5 * Core.MIN;
        if (late && sent != today) {
            show(c, DAY, "Підсумок дня", Quiet.text(q.day(today, now)), now);
            p.edit().putLong("summary", today).apply();
        } else if (!late && sent < midnight(now, -1)) {
            Quiet.Day d = q.day(midnight(now, -1), today);
            if (d.calm + d.alert > 60 * Core.MIN) show(c, DAY, "Підсумок за вчора", Quiet.text(d), now);
            p.edit().putLong("summary", midnight(now, -1)).apply();
        }
    }

    private static String title(Core.Event e) {
        String what = e.kind.isEmpty() ? "Загроза" : e.kind;
        if (e.fast()) return what.toUpperCase() + ": " + e.where;
        if (e.where.equals("область")) return "В області: " + what.toLowerCase();
        return (e.level == Core.NEAR ? "Біля тебе: " : e.level == Core.CITY ? "Місто: " : "Область: ") + e.where + " (" + what.toLowerCase() + ")";
    }

    /** Балістика, яку на екрані затулив дрон поруч. */
    private static String also() { return cur.fast == null || cur.fast == cur.top || cur.top.fast() ? "" : "Ще " + title(cur.fast) + ". "; }

    private static String link(Core.Event e) { return "https://t.me/" + e.src + "/" + e.id; }
    private static String cap(String s) { return s.substring(0, 1).toUpperCase() + s.substring(1); }
    private static String hm(long t) { return DateTimeFormatter.ofPattern("H:mm").format(Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())); }

    // ---- Сповіщення ----

    static final int STATE = 1, CITY = 2, LOUD = 3, CLEAR = 4, LOST_LOUD = 5, LOST_QUIET = 6, DAY = 7, HELD = 8;

    static synchronized void channels(Context c) {
        if (made) return;
        made = true;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel loud = new NotificationChannel("loud1", "Мій район і балістика", NotificationManager.IMPORTANCE_HIGH);
        // Звук будильника: лунає навіть у беззвучному режимі.
        loud.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.loud), new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        loud.enableVibration(true);
        loud.setVibrationPattern(new long[]{0, 600, 200, 600, 200, 600, 400, 600, 200, 600, 200, 600});
        loud.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(loud);
        nm.createNotificationChannel(new NotificationChannel("city", "Місто", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel("lost", "Звʼязок утрачено", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel("quiet", "Відбій і дрібниці, без звуку", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("state", "Постійний рядок стану", NotificationManager.IMPORTANCE_LOW));
    }

    static synchronized Notification state(Context c) {
        channels(c);
        long now = System.currentTimeMillis();
        String lost = started == 0 ? "" : lost(now), title, text;
        Official o = merged();
        String of = o == null ? "Офіційних даних ще немає" : !o.active ? "Офіційно: тривоги в районі немає"
                : "Офіційно: " + (o.level.equals("red") ? "червона " : o.level.equals("yellow") ? "жовта " : "") + "тривога в районі" + (o.since > 0 ? " з " + hm(o.since) : "");
        if (!lost.isEmpty()) { title = "ЗВʼЯЗОК УТРАЧЕНО"; text = cap(lost) + ". Покладайся на сирену."; }
        else {
            title = checked == 0 ? "Підключаюсь…" : cur.top == null ? "У каналах про Дніпро тихо" : title(cur.top);
            text = also() + (cur.top == null ? "" : Core.who(cur) + " о " + hm(cur.top.at) + ". ") + of + (checked == 0 ? "" : ". Перевірено " + hm(checked));
        }
        // Живий лічильник просто в шторці: скільки триває тиша або тривога.
        long raw = lost.isEmpty() && o != null && checked > 0 ? new Quiet(prefs(c).getString("quiet", "")).since() : 0, since = Math.abs(raw);
        if (since > 0 && !o.active) of = (raw < 0 ? "Без тривоги щонайменше з " : "Без тривоги з ") + hm(since);
        if (since > 0 && !o.active) text = also() + (cur.top == null ? "" : Core.who(cur) + " о " + hm(cur.top.at) + ". ") + of + ". Перевірено " + hm(checked);
        long hush = hush(c, now);
        long mute = mute(c, now);
        // Про «замучено» не пишемо: людина сама натиснула, а кнопка внизу й так каже «Увімкнути звук».
        if (mute == 0 && hush > 0) text += ". Тиха година до " + hm(hush);
        sig = title + "|" + text + "|" + since + "|" + mute;
        return new Notification.Builder(c, "state").setSmallIcon(R.drawable.n)
                .setColor(!lost.isEmpty() || cur.level >= Core.CITY ? 0xffff5a3c : 0xff7fb8a4)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open(c, STATE)).addAction(button(c, mute == 0)).setOngoing(true).setOnlyAlertOnce(true)
                .setShowWhen(since > 0).setUsesChronometer(since > 0).setWhen(since > 0 ? since : now)
                .setVisibility(Notification.VISIBILITY_PUBLIC).build();
    }

    private static long loudAt;

    /** У шторці лишається рядок стану й останнє сповіщення, а не вся історія. */
    private static void tidy(NotificationManager nm, int id) {
        long up = SystemClock.elapsedRealtime();
        boolean threat = id == LOUD || id == CITY || id == HELD;
        for (int old : new int[]{CLEAR, DAY}) if (old != id) nm.cancel(old);
        if (threat || id == CLEAR) for (int old : new int[]{CITY, HELD}) if (old != id) nm.cancel(old);
        // Гучне щойно прийшло й, може, ще лунає: тихіше сповіщення його не обриває.
        if (id == LOUD) loudAt = up;
        else if (id == CLEAR || threat && up - loudAt > 5 * Core.MIN) nm.cancel(LOUD);
    }

    static void show(Context c, int id, String title, String body, long when) {
        channels(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(id); // інакше повтор того самого сповіщення може пройти без звуку
        tidy(nm, id);
        Notification.Builder b = new Notification.Builder(c, id == LOUD ? "loud1" : id == CITY ? "city" : id == LOST_LOUD ? "lost" : "quiet")
                .setSmallIcon(R.drawable.n).setColor(id == CLEAR || id == DAY ? 0xff7fb8a4 : 0xffff5a3c)
                .setContentTitle(title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(id == LOUD ? Notification.CATEGORY_ALARM : Notification.CATEGORY_STATUS)
                .setWhen(when).setShowWhen(true).setTimeoutAfter((id == DAY ? 600 : id == CLEAR ? 60 : 30) * Core.MIN)
                .setContentIntent(open(c, id)).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (id == LOUD || id == CITY || id == LOST_LOUD) b.addAction(button(c, true));
        nm.notify(id, b.build());
    }

    private static Notification.Action button(Context c, boolean on) {
        PendingIntent pi = PendingIntent.getBroadcast(c, on ? 11 : 12, new Intent(c, Mute.class).setAction(on ? "on" : "off"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long now = System.currentTimeMillis(), end = Core.muteEnd(now, ZoneId.systemDefault());
        String label = !on ? "Увімкнути звук" : end - now <= 60 * Core.MIN ? "Замутити на годину" : "Замутити до " + hm(end);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.n), label, pi).build();
    }

    private static PendingIntent open(Context c, int code) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ---- Служба ----

    static void start(Context c) {
        if (!enabled(c)) return;
        watchdog(c);
        try { c.startForegroundService(new Intent(c, Watch.class)); }
        catch (Exception e) {
            Log.w("tryvoha", "служба", e);
            show(c, LOST_LOUD, "СПОСТЕРЕЖЕННЯ ЗУПИНЕНО", "Телефон не дав запуститися у фоні. Відкрий застосунок.", System.currentTimeMillis());
        }
    }

    /** Раз на 10 хвилин перевіряємо, чи система не вбила службу. */
    static void watchdog(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, Boot.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long t = System.currentTimeMillis() + 10 * Core.MIN;
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
    }

    static synchronized void stopped() { started = checked = 0; shown = ""; cur = new Core.Now(); }

    // ---- Для сторінки ----

    static synchronized JSONObject json(Context c) throws Exception {
        long now = System.currentTimeMillis(), clear = prefs(c).getLong("clear", 0);
        JSONObject j = new JSONObject().put("now", now).put("checked", checked).put("running", started > 0)
                .put("enabled", enabled(c)).put("lost", started == 0 ? "" : lost(now)).put("level", cur.level).put("nap", Watch.nap(c)).put("ask", !prefs(c).getBoolean("asked2", false)).put("restQuiet", prefs(c).getBoolean("restQuiet", false)).put("token", !token(c).isEmpty());
        if (cur.top != null) j.put("title", title(cur.top)).put("also", also()).put("sources", Core.who(cur)).put("at", cur.top.at);
        Official o = merged();
        if (o != null) j.put("official", new JSONObject().put("active", o.active).put("level", o.level).put("since", o.since));
        j.put("shade", shaded(c, o, now)).put("hush", hush(c, now)).put("mute", mute(c, now)).put("muteTo", Core.muteEnd(now, ZoneId.systemDefault())).put("daily", prefs(c).getBoolean("hushDaily", false))
                .put("from", prefs(c).getInt("hushFrom", 780)).put("to", prefs(c).getInt("hushTo", 900));
        JSONArray src = new JSONArray();
        for (int i = 0; i < 6; i++) {
            if (i == 5 && token(c).isEmpty()) continue;
            src.put(new JSONObject().put("name", i < 3 ? CH_NAMES[i] : Official.NAMES[i - 3]).put("ok", ok[i]).put("post", i < 3 ? postAt[i] : 0)
                    .put("err", err[i] == null ? "" : err[i]).put("link", i < 3 ? "https://t.me/s/" + CH[i] : ""));
        }
        j.put("src", src);
        List<Core.Event> l = new ArrayList<>(events.values());
        Collections.sort(l, (a, b) -> Long.compare(b.at, a.at));
        JSONArray ev = new JSONArray();
        for (Core.Event e : l) {
            if (ev.length() == 60) break;
            String name = "";
            for (int i = 0; i < 3; i++) if (CH[i].equals(e.src)) name = CH_NAMES[i];
            ev.put(new JSONObject().put("at", e.at).put("level", e.level).put("kind", e.kind).put("where", e.where).put("src", name)
                    .put("link", link(e)).put("old", e.at < clear - 2 * Core.MIN).put("paths", new JSONArray(e.paths)).put("cont", e.cont)
                    .put("live", now - e.at <= Core.ttl(e) && e.at >= clear - 2 * Core.MIN));
        }
        j.put("events", ev);
        Quiet q = new Quiet(prefs(c).getString("quiet", ""));
        j.put("since", q.since());
        JSONArray days = new JSONArray();
        for (int i = 0; i > -7; i--) {
            long a = midnight(now, i), b = Math.min(now - now % Core.MIN, midnight(now, i + 1)); // цілі хвилини, щоб сторінка не бачила «зміну» щосекунди
            Quiet.Day x = q.day(a, b);
            if (x.calm + x.alert == 0) continue;
            JSONArray parts = new JSONArray();
            for (long[] y : x.parts) parts.put(new JSONArray(new long[]{y[0], y[1], y[2]}));
            days.put(new JSONObject().put("from", a).put("to", midnight(now, i + 1)).put("text", Quiet.text(x)).put("calm", Quiet.len(x.calm)).put("parts", parts));
        }
        j.put("days", days);
        Set<String> m = mine(c);
        JSONArray pl = new JSONArray();
        for (Place p : Place.ALL) if (p.zone != 'O' && !p.id.equals("dnipro")) pl.put(new JSONObject().put("id", p.id).put("name", p.name).put("left", p.zone == 'L').put("on", m.contains(p.id)));
        JSONObject names = new JSONObject();
        for (Place[] set : new Place[][]{Place.ALL, Place.OUT}) for (Place p : set) names.put(p.id, p.name);
        return j.put("names", names).put("places", pl);
    }
}
