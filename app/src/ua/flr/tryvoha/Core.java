package ua.flr.tryvoha;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
        /** Шлях для мапи: кроки через «>», сусідні місця через «|». Перший крок порожній, якщо звідки летить, не сказано. */
        List<String> paths = new ArrayList<>();
        /** Пост продовжує попередній («далі на…», «розвернувся»), тож початок шляху можна взяти звідти. */
        boolean cont;
        /** Про які саме місця пост: id з Place. Порожньо, якщо про область загалом. */
        Set<String> spots = new HashSet<>();
        boolean fast() { return kind.equals("Балістика") || kind.equals("Ракета"); }
    }

    // ---- Сторінка каналу ----

    private static final Pattern ID = Pattern.compile("data-post=\"[^\"/]+/(\\d+)\""),
            TEXT = Pattern.compile("<div class=\"tgme_widget_message_text js-message_text[^>]*>(.*?)</div>", Pattern.DOTALL),
            TIME = Pattern.compile("<time datetime=\"([^\"]+)\"");

    static List<Post> posts(String page) {
        List<Post> out = new ArrayList<>();
        String cut = "<div class=\"tgme_widget_message_wrap";
        for (int a = page.indexOf(cut), z; a >= 0; a = z) {
            z = page.indexOf(cut, a + cut.length());
            String b = page.substring(a, z < 0 ? page.length() : z);
            Matcher id = ID.matcher(b), t = TEXT.matcher(b), d = TIME.matcher(b);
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
            OTHER = re("(?:щин(?:а|у|і|и)|област(?:ь|і))(?![а-яіїє])"),
            US_NO = re("не для нас|нам без загроз|по нам без|для ки[єї]в");

    private static final Pattern COUNT = re("(?<![а-яіїє])(?:одн[аеу]|один|дв[іа]|двоє|три|ще|нов(?:ий|а|і))(?![а-яіїє])[^,]{0,25}?(?:біля|над|повз|на|через|від|в районі|у бік|в бік)\\s"),
            COLOUR = re("червон(?!ий кам|ого кам)|🟥"), PALE = re("жовт(?![а-яіїє]* вод)|помаранч|🟨|🟧|світлі[шє]|відбій");

    /**
     * Який рівень для Дніпра оголошує канал: 1 червоний, -1 уже не червоний, 0 не сказано.
     * Це слова каналу, а не офіційні дані, і показуємо їх окремо.
     */
    static int colour(String text) {
        String t = text.toLowerCase().replace('\'', 'ʼ').replace('’', 'ʼ').replace('`', 'ʼ');
        int cut = t.indexOf("ℹ️ alerts live"), r = 0;
        if (cut >= 0) t = t.substring(0, cut);
        if (REPORT.matcher(t).find()) return 0;
        boolean here = false;
        for (String c : t.replaceAll("(?<![а-яіїє])м\\. ?", "м ").split("[\\n!;]|\\.(?:\\s|$)|(?<=🟥|🟧|🟨),")) {
            boolean red = COLOUR.matcher(c).find(), pale = PALE.matcher(c).find(), us = false, other = false, obl = false;
            for (Place q : Place.ALL) {
                if (!q.re.matcher(c).find()) continue;
                if (q.id.equals("obl")) obl = true; else if (q.zone == 'O' || q.id.equals("obuh")) other = true; else us = true;
            }
            if (us || other) here = us; // «Пішов в бік аеропорту. Червоний»: місце назвали реченням раніше
            if (red == pale) continue;
            if (red) { if (us || !other && (here || c.contains("трива") || c.contains("міст"))) r = 1; }
            else if (us || !other && !obl || obl && r == 0) r = -1;
        }
        return r;
    }

    private static final Pattern ANOTHER = re("(?<![а-яіїє])(?:інш(?:ий|а|і)|друг(?:ий|а)|трет(?:ій|я)|нов(?:ий|а)|ще (?:один|одна)|один|одна|перш(?:ий|а))(?![а-яіїє])"),
            CONT = re("далі|розверн|розворот|перел[іе]т|повертається|повернув|маневр|відвернув|кружля|назад|вже|^[⚠️⚡❗ ]*курс|^[⚠️⚡❗ ]*на "),
            SAME = re("^[\\s/,]*(?:(?:та|і|й)\\s)?[\\s/]*$"),
            GOAL = re("(?:на|до|бік|напрямку|напрямок|курс|курсом|—>|➡️?|→)\\s*(?:м |район[а-яіїє]* )?$"),
            BEARING = re("курс(?:ом)?\\s+(?:на\\s+)?(північн|південн|західн|східн)(?:ий|ому|им)(?:\\s|$)");

    /** Маршрути з поста: один пост часто описує кілька дронів. */
    static List<String> paths(String src, String flat, boolean city) {
        List<String> out = new ArrayList<>();
        String from = "";
        StringBuilder way = new StringBuilder();
        flat = flat.replaceAll(",\\s*(?:а |і )?(?=інш|друг|трет|ще од)", ";");
        for (String c : flat.split("[\\n!;+]|\\.(?:\\s|$)")) {
            if (c.trim().isEmpty() || CALM.matcher(c).find()) continue;
            if (ANOTHER.matcher(c).find() && (way.length() > 0 || !from.isEmpty())) { flush(out, from, way); from = ""; }
            // Усі назви речення в порядку появи
            java.util.TreeMap<Integer, Object[]> hits = new java.util.TreeMap<>();
            char[] rest = c.toCharArray();
            for (Place[] set : new Place[][]{Place.ALL, Place.OUT})
                for (Place q : set) {
                    if (q.id.equals("obl") || (src.equals(PVO) && q.zone != 'O' && q.zone != 'X' && !q.id.equals("dnipro"))) continue;
                    Matcher m = q.re.matcher(new String(rest));
                    while (m.find()) { Arrays.fill(rest, m.start(), m.end(), ' '); hits.put(m.start(), new Object[]{q, m.end()}); }
                }
            int end = -1; boolean wasFrom = false;
            for (java.util.Map.Entry<Integer, Object[]> h : hits.entrySet()) {
                Place q = (Place) h.getValue()[0];
                String pre = c.substring(0, h.getKey()), gap = end < 0 ? null : c.substring(end, h.getKey());
                boolean same = gap != null && SAME.matcher(gap).matches() && gap.trim().length() > 0;
                boolean origin = FROM.matcher(pre).find() || (same && wasFrom);
                boolean compass = q.zone == 'X' && q.id.length() < 3;
                end = (Integer) h.getValue()[1];
                if (origin) { if (from.isEmpty()) from = q.id; wasFrom = true; continue; }
                wasFrom = false;
                if (compass || q.zone == 'X') {
                    // «на захід» це напрямок, а «на півдні області» ні
                    if (!GOAL.matcher(pre).find() || c.substring(h.getKey(), end).endsWith("і")) continue;
                    if (way.length() == 0 && from.isEmpty()) continue;
                }
                if (q.id.equals("dnipro") && way.length() > 0) continue;
                if (("|" + way.toString().replace('>', '|') + "|").contains("|" + q.id + "|")) continue;
                way.append(same && way.length() > 0 ? "|" : ">").append(q.id);
            }
            Matcher b = BEARING.matcher(c);
            if (b.find() && way.length() > 0) way.append('>').append(b.group(1).equals("північн") ? "N" : b.group(1).equals("південн") ? "S" : b.group(1).equals("західн") ? "W" : "E");
            if (city && TOWN.matcher(c).find() && !src.equals(PVO) && way.indexOf("dnipro") < 0 && (way.length() == 0 || !from.isEmpty() || hits.size() == 1) && !c.contains("навколо")) way.append(">dnipro");
        }
        flush(out, from, way);
        return out;
    }

    private static void flush(List<String> out, String from, StringBuilder way) {
        String w = way.toString();
        way.setLength(0);
        // «на Дніпро. Курс на Тополь»: місто в цілому вже нічого не додає, коли є точніше місце
        if (w.startsWith(">dnipro>")) w = w.substring(7);
        if (w.isEmpty() && from.isEmpty()) return;
        if (w.isEmpty()) w = ">" + from; // «тривога на мопед від Запоріжжя»: показуємо, де він зараз
        if (w.equals(">" + from)) from = "";
        if (out.size() < 4) out.add(from + w);
    }

    static Event parse(String src, Post p, Set<String> mine) {
        Event e = level(src, p, mine);
        if (e == null) return null;
        String t = p.text.toLowerCase().replace('\'', 'ʼ').replace('’', 'ʼ').replace('`', 'ʼ');
        int cut = t.indexOf("ℹ️ alerts live");
        if (cut >= 0) t = t.substring(0, cut);
        t = t.trim().replaceAll("(?<![а-яіїє])м\\. ?", "м ").replace("н.п.", " ");
        if (e.fast()) {
            boolean here = e.level == NEAR && !TAGAN.matcher(e.where.toLowerCase()).find();
            String f = t.contains("крим") ? "krym" : TAGAN.matcher(t).find() ? "tagan" : t.contains("півдн") ? "S" : NORTH.matcher(t).find() ? "N" : "";
            if (e.level >= CITY && (here || !f.isEmpty())) e.paths.add(f + ">dnipro");
        } else {
            boolean all = false;
            for (String w : paths(src, t, e.level >= CITY)) {
                // Самі сторони світу без жодного місця: «з півдня на північ» над містом
                if (w.matches("[NSEW>]*")) { if (e.level < CITY || w.startsWith(">")) continue; w = w.substring(0, w.indexOf('>')) + ">dnipro"; }
                e.paths.add(w);
                all |= w.contains("dnipro");
            }
            if (e.where.equals("Дніпро") && !all) e.paths.add(">dnipro");
            e.cont = CONT.matcher(t).find() && !ANOTHER.matcher(t).find();
        }
        return e;
    }

    private static boolean ours(String t) {
        for (Place q : Place.ALL) if ((q.zone == 'O' && !q.id.equals("obl") || q.id.equals("dnipro")) && q.re.matcher(t).find()) return true;
        return t.contains("дніпропетр");
    }

    private static Event level(String src, Post p, Set<String> mine) {
        String t = p.text.toLowerCase().replace('\'', 'ʼ').replace('’', 'ʼ').replace('`', 'ʼ');
        int cut = t.indexOf("ℹ️ alerts live");
        if (cut >= 0) t = t.substring(0, cut);
        t = t.trim();
        if (t.isEmpty() || t.length() > 450 || t.startsWith("ℹ") || t.startsWith("📢") || REPORT.matcher(t).find()) return null;
        boolean pvo = src.equals(PVO);
        if (pvo && OTHER.matcher(t).find() && !ours(t)) return null; // «Запорізька область: …»
        boolean ball = BALL.matcher(t).find(), rocket = !ball && ROCKET.matcher(t).find();

        Event e = new Event();
        e.src = src; e.id = p.id; e.at = p.at;
        e.kind = ball ? "Балістика" : rocket ? "Ракета" : BAND.matcher(t).find() ? "Бандероль"
                : JET.matcher(t).find() ? "Реактивний дрон" : DRONE.matcher(t).find() ? "Дрон" : KAB.matcher(t).find() ? "КАБ" : "";

        LinkedHashSet<String> near = new LinkedHashSet<>(), city = new LinkedHashSet<>(), obl = new LinkedHashSet<>();
        boolean some = false; // «одне біля Солоне, маневрує»: про дрон, хоч слова «дрон» немає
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
            some |= !pvo && !c.contains("?") && (MOVE.matcher(bare).find() || COUNT.matcher(c).find());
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
                    e.spots.add(q.id);
                }
            }
            if (!pvo && !away && TOWN.matcher(c).find() && obl.isEmpty()) town = true;
        }
        if (near.size() > 1) { near.remove("лівий берег"); if (near.size() > 1) near.remove("правий берег"); }
        if (city.size() > 1) city.remove("Дніпро");
        if (town && city.isEmpty() && near.isEmpty()) { city.add("Дніпро"); e.spots.add("dnipro"); }
        if (e.spots.size() > 1) e.spots.remove("dnipro");
        if (e.spots.size() > 1) e.spots.remove("left");

        // «Негайно в укриття 🟥» без назви міста в дніпровському каналі означає Дніпро.
        if (!pvo && red && near.isEmpty() && city.isEmpty() && obl.isEmpty() && t.contains("укритт")) { city.add("Дніпро"); e.spots.add("dnipro"); }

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
        else if (!obl.isEmpty() && (!e.kind.isEmpty() || red || some && !(obl.size() == 1 && obl.contains("область")))) { e.level = OBLAST; e.where = join(obl); }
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
    static final class Now { int level, sources, total, fastSources; Event top, fast; }

    /** Дрон над точно названим чужим районом. «На Дніпро» без місця сюди не входить: це може бути й до тебе. */
    static boolean far(Event e) { return e.level == CITY && !e.fast() && !e.spots.isEmpty() && !e.spots.contains("dnipro"); }

    /** Про що можна дзвонити, якщо решту міста людина попросила показувати мовчки. */
    static List<Event> audible(List<Event> all, boolean restQuiet) {
        if (!restQuiet) return all;
        List<Event> out = new ArrayList<>();
        for (Event e : all) if (!far(e)) out.add(e);
        return out;
    }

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
        n.sources = sources(live, n.top, true);
        n.total = sources(live, n.top, false);
        if (n.fast != null) n.fastSources = sources(live, n.fast, false);
        return n;
    }

    private static boolean better(Event e, Event t) {
        if (t == null || e.level != t.level) return t == null || e.level > t.level;
        return rank(e) != rank(t) ? rank(e) > rank(t) : e.at > t.at;
    }

    /** @param exact рахувати лише тих, хто пише про те саме місце, а не про будь-який дрон над містом */
    private static int sources(List<Event> live, Event top, boolean exact) {
        Set<String> src = new HashSet<>();
        for (Event e : live) if (e.level >= Math.min(CITY, top.level) && e.fast() == top.fast() && (!exact || same(top, e))) src.add(e.src);
        return src.size();
    }

    private static boolean same(Event top, Event e) {
        if (top == e || top.fast() || top.spots.isEmpty() || top.spots.contains("dnipro")) return true;
        for (String s : e.spots) if (top.spots.contains(s)) return true;
        if (top.spots.contains("left")) for (Place p : Place.ALL) if (p.zone == 'L' && e.spots.contains(p.id)) return true;
        return false;
    }

    /** «пише 1 джерело, а про місто загалом 3» */
    static String who(Now n) { return times(n.sources) + (n.total > n.sources && n.level >= CITY ? ", а про місто загалом " + n.total : ""); }

    private static int rank(Event e) { return e.fast() ? 1 : 0; }

    /** Коли востаннє дзвонили й коли востаннє була загроза. Щоб не тарабанити на кожен пост про той самий дрон. */
    static final class Bell {
        long rang, seen, fastSeen, fastCity, city;
        /** Про що саме дзвонимо. */
        Event hit; String who = "";
        /** Тиха година: дрони не дзвонять, а складаються в held. Балістика й ракети дзвонять завжди. */
        boolean hush; Event held;
        /** Замучено все: балістика теж не дзвонить, а складається в heldFast. */
        boolean mute; Event heldFast;

        /** Повертає 3 гучно, 2 звичайний звук, 0 мовчки. Балістику рахуємо окремо: дрон над містом не має її заглушити. */
        int ring(Now n, long now) {
            int r = 0;
            hit = held = heldFast = null;
            Event f = n.fast, t = n.top;
            if (f != null) {
                if (f.level == NEAR && again(f, fastSeen, now)) r = NEAR;
                else if (f.level == CITY && f.at > Math.max(fastCity, fastSeen) + 8 * MIN) r = CITY;
                if (f.level == NEAR) fastSeen = Math.max(fastSeen, f.at); else fastCity = Math.max(fastCity, f.at);
                if (r > 0 && mute) { heldFast = f; r = 0; }
                if (r > 0) { hit = f; who = times(n.fastSources); }
            }
            if (t != null && !t.fast() && t.level == NEAR) {
                if (again(t, seen, now) && r < NEAR) { if (hush || mute) held = t; else { r = NEAR; hit = t; who = who(n); } }
                seen = Math.max(seen, t.at);
            }
            if (t != null && !t.fast() && t.level == CITY && t.at > city + 12 * MIN && now - rang > 8 * MIN && r == 0) { if (hush || mute) held = t; else { r = CITY; hit = t; who = who(n); } }
            if (t != null && !t.fast() && t.level >= CITY) city = Math.max(city, t.at);
            if (r > 0) rang = now;
            return r;
        }

        /** Після тиші у 8 хвилин це новий захід. Якщо триває без перерви, нагадуємо раз на 20 хвилин. */
        private boolean again(Event e, long last, long now) { return e.at > last + 8 * MIN || (e.at > last && now - rang > 20 * MIN); }
    }

    /**
     * Коли закінчиться тиха година. 0, якщо її зараз немає.
     * @param until разова, до цього часу; from, to: щоденна, хвилини від півночі, може переходити через північ; skip: кінець щоденної, яку сьогодні зняли
     */
    static long hushEnd(long now, long until, boolean daily, int from, int to, long skip, ZoneId z) {
        long end = until > now ? until : 0;
        if (!daily || from == to) return end;
        LocalDate d = Instant.ofEpochMilli(now).atZone(z).toLocalDate();
        for (int i = -1; i <= 0; i++) {
            long a = clock(d.plusDays(i), from, z), b = clock(d.plusDays(to > from ? i : i + 1), to, z);
            if (a <= now && now < b && b != skip) end = Math.max(end, b);
        }
        return end;
    }

    /** До якого часу глушить кнопка: уночі (20:00-8:00) до восьмої ранку, удень на годину. Завжди вмикається назад сама. */
    static long muteEnd(long now, ZoneId z) {
        java.time.ZonedDateTime t = Instant.ofEpochMilli(now).atZone(z);
        long hour = now + 60 * MIN;
        if (t.getHour() >= 8 && t.getHour() < 20) return hour;
        return Math.max(hour, clock(t.toLocalDate().plusDays(t.getHour() >= 20 ? 1 : 0), 480, z));
    }

    /**
     * Відбій тільки після двох спокійних відповідей, між якими минуло хоча б 25 секунд:
     * одна крива відповідь не дасть хибного відбою, навіть коли опитуємо часто.
     */
    static final class Clear {
        private long first;
        void alert() { first = 0; }
        boolean calm(long now) {
            if (first == 0 || now < first) { first = now; return false; }
            return now - first >= 25_000;
        }
    }

    private static long clock(LocalDate d, int min, ZoneId z) { return d.atTime(min / 60, min % 60).atZone(z).toInstant().toEpochMilli(); }

    static final Set<String> DEFAULT_MINE = new HashSet<>();
    static { for (Place p : Place.ALL) if (p.zone == 'L') DEFAULT_MINE.add(p.id); }

    static String times(int n) { return n == 1 ? "пише 1 джерело" : "пишуть " + n + " джерела"; }
}
