package ua.flr.tryvoha;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Розбір постів і рішення, чи дзвонити. Без Android, щоб перевіряти тестами. */
final class Core {
    static final long MIN = 60_000;
    static final int OBLAST = 1, CITY = 2, NEAR = 3;
    static final String PVO = "kpszsu", ALERTS = "dnipro_alerts", MONITOR = "dnipromonitor";

    static final class Post { long id, at; String text; }

    /** Те, що лишається від поста: де, що і наскільки серйозно. Сам текст далі не йде. */
    static final class Event {
        String src; long id, at; int level; String kind = "", where = "";
        boolean fast() { return kind.equals("Балістика") || kind.equals("Ракета"); }
    }

    // ---- Сторінка каналу ----

    private static final Pattern ID = Pattern.compile("data-post=\"[^\"/]+/(\\d+)\""),
            TEXT = Pattern.compile("<div class=\"tgme_widget_message_text js-message_text[^>]*>(.*?)</div>", Pattern.DOTALL),
            TIME = Pattern.compile("<time datetime=\"([^\"]+)\"");

    static List<Post> posts(String page) {
        List<Post> out = new ArrayList<>();
        String[] b = page.split("(?=<div class=\"tgme_widget_message_wrap)");
        for (int i = 1; i < b.length; i++) {
            Matcher id = ID.matcher(b[i]), t = TEXT.matcher(b[i]), d = TIME.matcher(b[i]);
            if (!id.find() || !d.find()) continue;
            Post p = new Post();
            p.id = Long.parseLong(id.group(1));
            p.at = OffsetDateTime.parse(d.group(1)).toInstant().toEpochMilli();
            p.text = t.find() ? plain(t.group(1)) : "";
            out.add(p);
        }
        return out;
    }

    private static String plain(String h) {
        h = h.replaceAll("<br\\s*/?>", "\n").replaceAll("<[^>]+>", "");
        Matcher m = Pattern.compile("&#(\\d+);").matcher(h);
        StringBuffer s = new StringBuffer();
        while (m.find()) m.appendReplacement(s, Matcher.quoteReplacement(new String(Character.toChars(Integer.parseInt(m.group(1))))));
        m.appendTail(s);
        return s.toString().replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&").trim();
    }

    // ---- Розбір ----

    private static Pattern re(String s) { return Pattern.compile(s, Pattern.UNICODE_CASE); }

    private static final Pattern
            REPORT = re("обстановка на|збито/подавлено|наслідк|донат|https?:|@[a-z_]+bot|збір на|кинули|нагадуємо|впродовж ночі|високому рівні"),
            BALL = re("баліст|іскандер|(?<![а-яіїє])бб(?![а-яіїє])|фіолетов|🟪|☄|азимут вих|напрямок вих|ще вих[оі]д|вих[оі]ди? з "),
            ROCKET = re("ракет|крилат|швидкісн|(?<![а-яіїє])кр(?![а-яіїє])|циркон|калібр"),
            BAND = re("бандерол"), JET = re("реакт"), KAB = re("(?<![а-яіїє])каб(?:и|ів|ам|у|а)?(?![а-яіїє])|💣"),
            DRONE = re("мопед|дрон|бпла|шахед|турб"),
            // Речення, які не про загрозу зараз. Звіти про роботу ППО і влучання теж відпадають тут.
            CALM = re("без (?:[а-яіїє]+ )?загроз|мінус|збит|збил|збив|чисто|не фіксу|зникл?|відбій|відбою|вибух|почули|приліт|прильот|влуч|💥|жовт(?!ог|[а-яіїє]* вод)|🟨|світліш|дорозвідк"
                    + "|не для нас|обійшло|відпочив|видих|догнал|немає|все ще далеко|загинул|(?<![а-яіїє])було(?![а-яіїє])|горить|горять|пошкоджен"),
            AWAY = re("вил[іе]т[а-яіїє]* (?:в|у|на) (?:область|бік)|відлітає|відвернув|поза меж|облетів|вилетіл|сповзає в область|залишає"),
            HOT = re("🟥|🟧|червон|помаранч|жовтогар"),
            MOVE = re("курс|рух(?:а|\\s|$)|летить|маневр|заходить|прол[іе]т|кружля|перел[іе]т|напрямк"),
            FROM = re("(?<![а-яіїє])(?:від|з|зі|із|між)\\s+(?:м |району |боку |сторони )?$"),
            TO = re("(?:на|над|до|у|в|по|біля|повз|бік|напрямку|курс|курсом|сектор|через|навколо|—>|➡️?|/)\\s*(?:сектор[а-яіїє]* |м |район[а-яіїє]* |міст[а-яіїє]* )?$"),
            TOWN = re("(?:на|над|до|бік|напрямку|навколо|у|в) міст(?:о|а|ом|і)(?![а-яіїє])|кружля[а-яіїє]* містом|двома берегами"),
            NORTH = re("півноч|північ|брянськ|смоленськ|воронеж|воронєж|курськ"), TAGAN = re("таганр"),
            US_NO = re("не для нас|нам без загроз|по нам без|для ки[єї]в");

    static Event parse(String src, Post p, Set<String> mine) {
        String t = p.text.toLowerCase().replace('\'', 'ʼ').replace('’', 'ʼ').replace('`', 'ʼ');
        int cut = t.indexOf("ℹ️ alerts live");
        if (cut >= 0) t = t.substring(0, cut);
        t = t.trim();
        if (t.isEmpty() || t.length() > 450 || t.startsWith("ℹ") || t.startsWith("📢") || REPORT.matcher(t).find()) return null;
        boolean pvo = src.equals(PVO);
        boolean ball = BALL.matcher(t).find(), rocket = !ball && ROCKET.matcher(t).find();

        Event e = new Event();
        e.src = src; e.id = p.id; e.at = p.at;
        e.kind = ball ? "Балістика" : rocket ? "Ракета" : BAND.matcher(t).find() ? "Бандероль"
                : JET.matcher(t).find() ? "Реактивний дрон" : DRONE.matcher(t).find() ? "Дрон" : KAB.matcher(t).find() ? "КАБ" : "";

        LinkedHashSet<String> near = new LinkedHashSet<>(), city = new LinkedHashSet<>(), obl = new LinkedHashSet<>();
        boolean live = false, town = false, calm = false, red = false, shortPost = t.length() < 60;
        String flat = t.replaceAll("(?<![а-яіїє])м\\. ?", "м ").replace("н.п.", " ");
        for (String c : flat.split("[\\n!;+]|\\.(?:\\s|$)")) {
            if (c.trim().isEmpty() || CALM.matcher(c).find()) { calm = true; continue; }
            boolean away = AWAY.matcher(c).find();
            String bare = c.replaceAll("чер[а-яіїє]* кам[а-яіїєʼ]*", "");
            boolean hot = HOT.matcher(bare).find();
            red |= hot;
            boolean threat = !e.kind.isEmpty() || hot || MOVE.matcher(bare).find() || (shortPost && !c.contains("?"));
            if (ball && Pattern.compile("балі|лет[иі]|вих[оі]д|укритт|сид[іи]|загроз|уважно|крим|🟪|☄").matcher(c).find()) live = true;
            char[] rest = c.toCharArray();
            for (Place q : Place.ALL) {
                if (pvo && !q.id.equals("dnipro") && q.zone != 'O') continue;
                Matcher m = q.re.matcher(new String(rest));
                while (m.find()) {
                    String pre = c.substring(0, m.start());
                    Arrays.fill(rest, m.start(), m.end(), ' ');
                    if (FROM.matcher(pre).find()) { obl.add(q.zone == 'O' ? q.name : "область"); continue; }
                    if (!threat && !TO.matcher(pre).find()) continue;
                    if (q.zone == 'O' || away) obl.add(q.zone == 'O' ? q.name : "область");
                    else if (mine.contains(q.id)) near.add(q.name);
                    else city.add(q.name);
                }
            }
            if (!pvo && !away && TOWN.matcher(c).find() && obl.isEmpty()) town = true;
        }
        if (near.size() > 1) near.remove("лівий берег");
        if (city.size() > 1) city.remove("Дніпро");
        if (town && city.isEmpty() && near.isEmpty()) city.add("Дніпро");

        // «Негайно в укриття 🟥» без назви міста в дніпровському каналі означає Дніпро.
        if (!pvo && red && near.isEmpty() && city.isEmpty() && obl.isEmpty() && t.contains("укритт")) city.add("Дніпро");

        if (ball || rocket) {
            if (US_NO.matcher(t).find()) return null;
            if (ball && calm && t.contains("без загроз") && near.isEmpty() && city.isEmpty()) return null;
            if (ball && !live && near.isEmpty() && city.isEmpty()) return null;
            if (!near.isEmpty() || !city.isEmpty()) { e.level = NEAR; e.where = "Дніпро"; return e; }
            if (rocket) { if (obl.isEmpty()) return null; e.level = OBLAST; e.where = join(obl); return e; }
            if (TAGAN.matcher(t).find()) { e.level = NEAR; e.where = "з Таганрога"; return e; }
            if (NORTH.matcher(t).find()) { e.level = OBLAST; e.where = "з півночі"; return e; }
            if (!obl.isEmpty()) { e.level = CITY; e.where = join(obl); return e; }
            if (pvo && !t.contains("загроза")) return null; // «на Київ», «на Полтавщині»
            e.level = CITY; e.where = t.contains("крим") ? "з Криму" : t.contains("півдн") ? "з півдня" : "напрямок не вказано";
            return e;
        }
        if (!near.isEmpty()) { e.level = NEAR; e.where = join(near); }
        else if (!city.isEmpty()) { e.level = CITY; e.where = join(city); }
        else if (!obl.isEmpty() && (!e.kind.isEmpty() || red)) { e.level = OBLAST; e.where = join(obl); }
        else return null;
        return e;
    }

    private static String join(Set<String> s) {
        List<String> l = new ArrayList<>(s);
        if (l.size() > 1) l.remove("область");
        return String.join(", ", l.subList(0, Math.min(3, l.size())));
    }

    // ---- Стан ----

    /** top: найсерйозніше зараз. fast: балістика чи ракета, навіть якщо поруч кружляє дрон і top саме він. */
    static final class Now { int level, sources, fastSources; Event top, fast; }

    static long ttl(Event e) { return (e.level == OBLAST ? 20 : e.fast() ? 12 : 10) * MIN; }

    /** @param clear час останнього офіційного відбою: старіші за нього пости вже не рахуються */
    static Now now(List<Event> all, long now, long clear) {
        Now n = new Now();
        List<Event> live = new ArrayList<>();
        for (Event e : all) if (now - e.at <= ttl(e) && e.at >= clear - 2 * MIN) live.add(e);
        for (Event e : live) {
            if (better(e, n.top)) n.top = e;
            if (e.fast() && e.level >= CITY && better(e, n.fast)) n.fast = e;
        }
        if (n.top == null) return n;
        n.level = n.top.level;
        n.sources = sources(live, n.top);
        if (n.fast != null) n.fastSources = sources(live, n.fast);
        return n;
    }

    private static boolean better(Event e, Event t) {
        if (t == null || e.level != t.level) return t == null || e.level > t.level;
        return rank(e) != rank(t) ? rank(e) > rank(t) : e.at > t.at;
    }

    private static int sources(List<Event> live, Event top) {
        Set<String> src = new HashSet<>();
        for (Event e : live) if (e.level >= Math.min(CITY, top.level) && e.fast() == top.fast()) src.add(e.src);
        return src.size();
    }

    private static int rank(Event e) { return e.fast() ? 1 : 0; }

    /** Коли востаннє дзвонили й коли востаннє була загроза. Щоб не тарабанити на кожен пост про той самий дрон. */
    static final class Bell {
        long rang, seen, fastSeen, fastCity, city;
        /** Про що саме дзвонимо. */
        Event hit; int sources;

        /** Повертає 3 гучно, 2 звичайний звук, 0 мовчки. Балістику рахуємо окремо: дрон над містом не має її заглушити. */
        int ring(Now n, long now) {
            int r = 0;
            hit = null;
            Event f = n.fast, t = n.top;
            if (f != null) {
                if (f.level == NEAR && again(f, fastSeen, now)) r = NEAR;
                else if (f.level == CITY && f.at > Math.max(fastCity, fastSeen) + 8 * MIN) r = CITY;
                if (f.level == NEAR) fastSeen = Math.max(fastSeen, f.at); else fastCity = Math.max(fastCity, f.at);
                if (r > 0) { hit = f; sources = n.fastSources; }
            }
            if (t != null && !t.fast() && t.level == NEAR) {
                if (again(t, seen, now) && r < NEAR) { r = NEAR; hit = t; sources = n.sources; }
                seen = Math.max(seen, t.at);
            }
            if (t != null && !t.fast() && t.level == CITY && t.at > city + 12 * MIN && now - rang > 8 * MIN && r == 0) { r = CITY; hit = t; sources = n.sources; }
            if (t != null && !t.fast() && t.level >= CITY) city = Math.max(city, t.at);
            if (r > 0) rang = now;
            return r;
        }

        /** Після тиші у 8 хвилин це новий захід. Якщо триває без перерви, нагадуємо раз на 20 хвилин. */
        private boolean again(Event e, long last, long now) { return e.at > last + 8 * MIN || (e.at > last && now - rang > 20 * MIN); }
    }

    static final Set<String> DEFAULT_MINE = new HashSet<>();
    static { for (Place p : Place.ALL) if (p.zone == 'L') DEFAULT_MINE.add(p.id); }

    static String times(int n) { return n == 1 ? "пише 1 джерело" : "пишуть " + n + " джерела"; }
}
