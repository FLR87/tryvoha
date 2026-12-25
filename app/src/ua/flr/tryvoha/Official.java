package ua.flr.tryvoha;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Офіційна тривога саме для Дніпровського району. Відбій береться тільки звідси. */
final class Official {
    boolean active; String level = ""; long since;
    /** Коли джерело востаннє оновило файл і найсвіжіша зміна в ньому. */
    private long modified, newest;

    static final String OBL = "Дніпропетровська область", DISTRICT = "Дніпровський район";
    static final String[] IDS = {"siren", "klymenko", "alerts"};
    static final String[] NAMES = {"siren.pp.ua", "vadimklimenko.com", "alerts.in.ua"};
    static final String[] URLS = {"https://siren.pp.ua/api/v3/alerts", "https://vadimklimenko.com/map/statuses.json",
            "https://api.alerts.in.ua/v1/alerts/active.json"};

    /** @param modified заголовок Last-Modified або 0 */
    static Official parse(int src, String body, long modified, long now) throws Exception {
        Official o = new Official();
        // Зависле джерело відповідає бадьоро, але старим. Klymenko оновлює файл щохвилини, а в siren видно тільки
        // початок чинних тривог, тому там чекаємо добу: стільки без жодної нової тривоги в країні не буває.
        o.modified = modified;
        if (src == 0) o.newest = newest(body, now);
        o.check(src, now);
        if (src == 0) siren(o, new JSONArray(body));
        else if (src == 1) klymenko(o, new JSONObject(body));
        else alerts(o, new JSONObject(body));
        return o;
    }

    /** Чи не застигло джерело. Перевіряємо і тоді, коли воно каже «нічого не змінилось». */
    void check(int src, long now) throws Exception {
        if (src == 1 && modified > 0 && now - modified > 5 * Core.MIN || src == 0 && now - newest > 24 * 60 * Core.MIN) throw new Exception("дані застигли");
    }

    private static final Pattern STAMP = Pattern.compile("20\\d\\d-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d");

    static long newest(String body, long now) {
        String top = "", limit = Instant.ofEpochMilli(now + 10 * Core.MIN).toString();
        for (Matcher m = STAMP.matcher(body); m.find(); ) if (m.group().compareTo(top) > 0 && m.group().compareTo(limit) < 0) top = m.group();
        return top.isEmpty() ? 0 : Instant.parse(top + "Z").toEpochMilli();
    }

    private static long time(String s) {
        try { return OffsetDateTime.parse(s).toInstant().toEpochMilli(); } catch (Exception e) { return 0; }
    }

    private void on(String lvl, long at) {
        active = true;
        if (lvl.equalsIgnoreCase("red")) level = "red"; else if (lvl.equalsIgnoreCase("yellow") && level.isEmpty()) level = "yellow";
        if (at > 0 && (since == 0 || at < since)) since = at;
    }

    private static void siren(Official o, JSONArray all) throws Exception {
        if (all.length() == 0) throw new Exception("порожня відповідь");
        for (int i = 0; i < all.length(); i++) {
            JSONArray a = all.getJSONObject(i).optJSONArray("activeAlerts");
            for (int j = 0; a != null && j < a.length(); j++) {
                JSONObject x = a.getJSONObject(j);
                String id = x.optString("regionId");
                // 44: Дніпровський район, 9: уся область.
                if (!"AIR".equals(x.optString("type")) || !(id.equals("44") || id.equals("9"))) continue;
                JSONArray l = x.optJSONArray("activeAlertLevels");
                if (l == null || l.length() == 0) o.on("", time(x.optString("lastUpdate")));
                for (int k = 0; l != null && k < l.length(); k++) o.on(l.getJSONObject(k).optString("alertLevel"), time(l.getJSONObject(k).optString("createdAt")));
            }
        }
    }

    private static void klymenko(Official o, JSONObject j) throws Exception {
        JSONObject s = j.getJSONObject("states").getJSONObject(OBL);
        if (s.getBoolean("enabled")) o.on(s.optString("alert_level"), time(s.optString("enabled_at")));
        JSONObject d = s.getJSONObject("districts").optJSONObject(DISTRICT);
        if (d != null && d.getBoolean("enabled")) o.on(d.optString("alert_level"), time(d.optString("enabled_at")));
    }

    private static void alerts(Official o, JSONObject j) throws Exception {
        JSONArray a = j.getJSONArray("alerts");
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            String t = x.optString("location_title");
            boolean here = t.equals(OBL) || t.equals(DISTRICT) || t.startsWith("м. Дніпро") || t.startsWith("Дніпровська територіальна");
            if (here && "air_raid".equals(x.optString("alert_type")) && x.isNull("finished_at"))
                o.on(x.optString("alert_level"), time(x.optString("started_at")));
        }
    }
}
