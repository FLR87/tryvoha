package ua.flr.tryvoha;

import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Без аргументів: тести на справжніх постах. З аргументом live: перевірка живих джерел. */
public class Check {
    static int bad;
    static void is(String what, Object a, Object b) { if (!String.valueOf(a).equals(String.valueOf(b))) { bad++; System.out.println("ПОМИЛКА " + what + ": " + a + ", а треба " + b); } }

    static final long T = Instant.parse("2026-12-17T20:00:00Z").toEpochMilli();
    static Core.Event ev(String src, String text, long at) {
        Core.Post p = new Core.Post(); p.id = at; p.at = at; p.text = text;
        return Core.parse(src, p, Core.DEFAULT_MINE);
    }
    static void post(String src, String text, String want) {
        Core.Event e = ev(src, text, T);
        is(text.replace('\n', '/'), e == null ? "-" : e.level + " " + e.kind + " | " + e.where, want);
    }

    static void way(String src, String text, String want) {
        Core.Event e = ev(src, text, T);
        is("шлях " + text.replace('\n', '/'), e == null ? "-" : e.paths, want);
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) { live(); return; }
        String P = Core.PVO, A = Core.ALERTS, M = Core.MONITOR, TAIL = "\n\n \nℹ️ Alerts Live • 🤙 Зворотний зв’язок";
        // Балістика
        post(P, "☄️ Загроза застосування балістичного озброєння з таганрогу.", "3 Балістика | з Таганрога");
        post(P, "🚀Балістика курсом на Дніпро.", "3 Балістика | Дніпро");
        post(P, "🚀Ще ракета на Дніпро", "3 Ракета | Дніпро");
        post(P, "☄️ Загроза застосування балістичного озброєння з півдня.", "2 Балістика | з півдня");
        post(P, "☄️ Загроза застосування балістичного озброєння з півночі.", "1 Балістика | з півночі");
        post(P, "🚀Балістична ракета на Київ", "-");
        post(P, "📢 Відбій загрози застосування  балістичного озброєння.", "-");
        post(A, "Підтверджено. Азимут виходу - м. Дніпро. Ми червоні. Негайно в укриття🟥️" + TAIL, "3 Балістика | Дніпро");
        post(A, "+ ще виходи. Перебувати в укритті. Напрямок виходу за даними розвідки - Дніпро + область 🟥️" + TAIL, "3 Балістика | Дніпро");
        post(A, "Бути в укритті. Це ще не все 🟥️ Є ще цілі" + TAIL, "2  | Дніпро");
        post(A, "ББ з Криму, область фіолетовий 🟪." + TAIL, "2 Балістика | область");
        post(M, "💥 вибухи, це балістика з Таганрогу.\n\nЩе летить!", "3 Балістика | з Таганрога");
        post(M, "❗️ на Дніпро балістика !!", "3 Балістика | Дніпро");
        post(M, "❗️ тривога через балістику зі Смоленська.\n\nЗагроза для Києва.\n\nНе для нас.", "-");
        post(M, "ℹ️ по Дніпру кинули від х5 балістичних ракет Іскандер-М з Таганрогу.", "-");
        post(A, "Кривий Ріг червоний 🟥\nДекілька крилатих ракет в районі Софіївки, курс північний" + TAIL, "1 Ракета | Кривий Ріг, Софіївка");
        // Мій район
        post(M, "⚠️ мопед на калинову/янтарну", "3 Дрон | Калинова, Янтарна");
        post(M, "⚠️ мопед далі курсом на Лівобережний-3.\n\nСектор Караван.", "3 Дрон | Лівобережний, Караван");
        post(M, "Мопед на Північний —> Самарівка —> Підгородне.", "3 Дрон | Самарівка, Північний");
        post(A, "Реактивний у напрямку Ігрень/Лівобережжя Дніпра 🟥" + TAIL, "3 Реактивний дрон | лівий берег");
        post(A, "Лівий берег" + TAIL, "3  | лівий берег");
        // Місто
        post(M, "Мопед над ЮМЗ —> курс на петровського/вокзал", "2 Дрон | ЮМЗ, Петровського, Вокзал");
        post(A, "Заходить на місто через Тополя." + TAIL, "2  | Тополя");
        post(A, "Від Придніпровськ напрямок на Перемогу/Сокіл" + TAIL, "2  | Перемога, Сокіл");
        post(A, "Дніпро помаранчевий 🟧\nНа бандероль з Нікополя, у бік міста, через Солоне" + TAIL, "2 Бандероль | Дніпро");
        post(A, "Кружляє містом" + TAIL, "2  | Дніпро");
        post(P, "🏍 Дніпропетровщина: Реактивні БпЛА повз Синельникове, курсом на Дніпро.", "2 Реактивний дрон | Дніпро");
        // Область
        post(A, "Синельникове червоний 🟥 реактивний  у напрямку міста" + TAIL, "1 Реактивний дрон | Синельникове");
        post(A, "Павлоград червоний 🟥" + TAIL, "1  | Павлоград");
        post(P, "💣 КАБи на Дніпропетровщину!", "1 КАБ | область");
        // Не загроза: затишшя, робота ППО, влучання, звіти
        post(M, "💥 мопед догнали.\n\nМінус.\n\nЯк ви?", "-");
        post(M, "💥 почули, це був мопед над Придніком.\n\nДніпром чисто.", "-");
        post(M, "⚠️ жовта тривога на мопед на Солоне.\n\nБез загроз Дніпру зараз.", "-");
        post(M, "❗️Наслідки атаки на Дніпро.\n\nГорять автомобілі на парковці", "-");
        post(A, "Дніпро жовтіємо 🟨️️\nМінус турба" + TAIL, "-");
        post(A, "Дніпро поки без загроз." + TAIL, "-");
        post(P, "🏍 Реактивний БпЛА на Харків", "-");

        // Стан: джерела, давність, відбій
        List<Core.Event> l = new ArrayList<>(Arrays.asList(ev(M, "Мопед на Перемогу", T), ev(A, "Дрон на Ігрень", T + 60_000), ev(P, "🏍 Реактивний БпЛА над Дніпром.", T + 30_000)));
        is("джерела", Core.who(Core.now(l, T + 2 * Core.MIN, 0)), "пише 1 джерело, а про місто загалом 3");
        is("джерела про те саме", Core.who(Core.now(Arrays.asList(ev(M, "мопед на Слобожанське", T), ev(A, "Реактивний на Слобожанське", T), ev(P, "🏍 БпЛА курсом на Дніпро.", T)), T, 0)), "пишуть 2 джерела, а про місто загалом 3");
        is("рівень", Core.now(l, T + 2 * Core.MIN, 0).level, 2);
        is("давність", Core.now(l, T + 12 * Core.MIN, 0).level, 0);
        is("після відбою", Core.now(l, T + 5 * Core.MIN, T + 4 * Core.MIN).level, 0);
        l.add(ev(M, "мопед на калинову", T + 5 * Core.MIN));
        is("новий пост після відбою", Core.now(l, T + 5 * Core.MIN, T + 4 * Core.MIN).level, 3);
        l.add(ev(P, "☄️ Загроза застосування балістичного озброєння з півдня.", T + 5 * Core.MIN));
        is("дрон біля мене важливіший за далеку загрозу", Core.now(l, T + 6 * Core.MIN, 0).top.where, "Калинова");
        l.add(ev(P, "🚀Балістика курсом на Дніпро.", T + 4 * Core.MIN));
        is("балістика на Дніпро найважливіша", Core.now(l, T + 6 * Core.MIN, 0).top.kind, "Балістика");

        // Дзвінок: раз на захід, балістика дзвонить навіть одразу після дрона
        Core.Bell b = new Core.Bell();
        List<Core.Event> m = new ArrayList<>();
        m.add(ev(M, "мопед на калинову", T));
        is("гучно", b.ring(Core.now(m, T, 0), T), 3);
        m.add(ev(A, "Лівий берег", T + Core.MIN));
        is("той самий захід мовчки", b.ring(Core.now(m, T + Core.MIN, 0), T + Core.MIN), 0);
        m.add(ev(M, "❗️ на Дніпро балістика !!", T + 2 * Core.MIN));
        is("балістика перебиває", b.ring(Core.now(m, T + 2 * Core.MIN, 0), T + 2 * Core.MIN), 3);
        m.add(ev(M, "мопед на калинову", T + 15 * Core.MIN));
        is("новий захід", b.ring(Core.now(m, T + 15 * Core.MIN, 0), T + 15 * Core.MIN), 3);

        // Загроза з Криму, коли поруч кружляє дрон
        m.add(ev(P, "☄️ Загроза застосування балістичного озброєння з півдня.", T + 16 * Core.MIN));
        is("балістика не губиться за дроном", b.ring(Core.now(m, T + 16 * Core.MIN, 0), T + 16 * Core.MIN) + b.hit.where, "2з півдня");
        m.add(ev(A, "Балістика з Криму 🟪", T + 17 * Core.MIN));
        is("та сама балістика мовчки", b.ring(Core.now(m, T + 17 * Core.MIN, 0), T + 17 * Core.MIN), 0);
        m.add(ev(M, "❗️ балістика на Дніпро.", T + 18 * Core.MIN));
        is("полетіла на Дніпро: гучно", b.ring(Core.now(m, T + 18 * Core.MIN, 0), T + 18 * Core.MIN), 3);

        // Тиха година: дрони мовчки, балістика дзвонить
        Core.Bell h = new Core.Bell(); h.hush = true;
        List<Core.Event> hl = new ArrayList<>(Arrays.asList(ev(M, "мопед на калинову", T)));
        is("дрон у тиху годину", h.ring(Core.now(hl, T, 0), T) + (h.held == null ? "" : h.held.where), "0Калинова");
        hl.add(ev(P, "☄️ Загроза застосування балістичного озброєння з півдня.", T + Core.MIN));
        hl.add(ev(M, "мопед на янтарну", T + 10 * Core.MIN));
        is("балістика в тиху годину", h.ring(Core.now(hl, T + 10 * Core.MIN, 0), T + 10 * Core.MIN) + h.hit.where, "2з півдня");
        hl.add(ev(M, "❗️ на Дніпро балістика !!", T + 11 * Core.MIN));
        is("балістика на Дніпро в тиху годину", h.ring(Core.now(hl, T + 11 * Core.MIN, 0), T + 11 * Core.MIN), 3);
        java.time.ZoneId z = java.time.ZoneId.of("Europe/Kiev"); // T: 22:00 у Києві
        long H = 60 * Core.MIN;
        is("немає тихої години", Core.hushEnd(T, 0, false, 780, 900, 0, z), 0);
        is("разова", Core.hushEnd(T, T + H, false, 780, 900, 0, z), T + H);
        is("разова минула", Core.hushEnd(T, T - 1, false, 780, 900, 0, z), 0);
        is("щоденна вдень, а зараз вечір", Core.hushEnd(T, 0, true, 780, 900, 0, z), 0);
        is("щоденна через північ", Core.hushEnd(T, 0, true, 21 * 60, 7 * 60, 0, z), T + 9 * H);
        is("щоденна після півночі", Core.hushEnd(T + 4 * H, 0, true, 21 * 60, 7 * 60, 0, z), T + 9 * H);
        is("щоденна скінчилась", Core.hushEnd(T + 9 * H, 0, true, 21 * 60, 7 * 60, 0, z), 0);
        is("щоденну сьогодні зняли", Core.hushEnd(T, 0, true, 21 * 60, 7 * 60, T + 9 * H, z), 0);

        // Кнопка «Замутити»: мовчить усе, навіть балістика на Дніпро
        Core.Bell w = new Core.Bell(); w.mute = w.hush = true;
        List<Core.Event> wl = new ArrayList<>(Arrays.asList(ev(M, "мопед на калинову", T), ev(M, "❗️ на Дніпро балістика !!", T)));
        is("замучено", w.ring(Core.now(wl, T, 0), T) + w.heldFast.where + (w.hit == null), "0Дніпроtrue");
        is("дрон замучено", w.ring(Core.now(Arrays.asList(ev(M, "мопед на калинову", T)), T, 0), T) + w.held.where, "0Калинова");
        w.mute = w.hush = false;
        wl.add(ev(M, "❗️ на Дніпро балістика !!", T + 9 * Core.MIN));
        is("звук повернувся", w.ring(Core.now(wl, T + 9 * Core.MIN, 0), T + 9 * Core.MIN), 3);
        is("замутити о 22:00", Core.muteEnd(T, z), T + 10 * H);
        is("замутити о 3:00", Core.muteEnd(T + 5 * H, z), T + 10 * H);
        is("замутити о 7:30", Core.muteEnd(T + 19 * H / 2, z), T + 21 * H / 2);
        is("замутити вдень", Core.muteEnd(T - 8 * H, z), T - 7 * H);

        // Рівень зі слів каналу
        is("червоніємо", Core.colour("Дніпро червоніємо 🟥з півдня заходить на місто" + TAIL), 1);
        is("червоний триває", Core.colour("Кружляє між Дніпром і Камʼянським. \nЧервоний триває 🟥" + TAIL), 1);
        is("не наш", Core.colour("Синельникове червоний 🟥.\n\nДніпро жовтогарячий 🟧." + TAIL), -1);
        is("жовтий", Core.colour("Дорозвідка. Жовтий 🟨 з 18:30." + TAIL), -1);
        is("чужий червоний", Core.colour("Павлоград червоний 🟥" + TAIL), 0);
        is("Жовті Води", Core.colour("Жовті Води червоний 🟥" + TAIL), 0);
        is("місце реченням раніше", Core.colour("Пішов в бік аеропорту. Червоний 🟥." + TAIL), 1);
        is("червоне місто, жовта область", Core.colour("Дніпро, Самар червоніємо 🟥\nРешта області жовтий 🟨" + TAIL), 1);
        is("сусіди червоні, ми ні", Core.colour("Дніпро помаранчевий 🟧, Кам'янське червоний 🟥" + TAIL), -1);
        is("без кольору", Core.colour("Проліт правобережжям у напрямку Лівобережжя. Іде дуже низько" + TAIL), 0);
        post(A, "Одне біля Солоне. Маневрує." + TAIL, "1  | Солоне");

        // Маршрути для мапи
        way(M, "⚠️мопед перелітає на Обухівку —> Лівобережний —> Караван.", "[>obuh>lb3>karav]");
        way(M, "⚠️ мопед від Камʼянського на Тополь/Квартал.\n\nБуде гучно!", "[kam>topol|kvart]");
        way(M, "⚠️ мопед з півночі на Підгородне.", "[N>pidhor]");
        way(M, "⚠️ тривога на реактивний мопед у бік Дніпра від Запоріжжя.", "[zp>dnipro]");
        way(M, "⚠️ два реактивних на Дніпро.\n\nОдин з півночі на Новік і до нас, інший біля Придніка", "[>dnipro, N>samar, >prydn]");
        way(M, "⚡️мопед сповзає біля Синельникове і далі на Запоріжжя.", "[>syn>zp]");
        way(P, "🏍 Реактивні БпЛА курсом на Дніпро зі сходу.", "[E>dnipro]");
        way(M, "❗️балістика з Криму.", "[krym>dnipro]");
        way(A, "Кривий Ріг червоний весь, 2 над містом" + TAIL, "[>kr]");
        way(P, "🏍 Запорізька область: реактивні БпЛА курсом на Вільнянськ", "-");

        // Облік тиші
        Quiet u = new Quiet("");
        u.add(T, Quiet.CALM, 0, T);
        is("початку не бачили", u.since(), -T);
        u.add(T + 60 * Core.MIN, Quiet.ALERT, T + 60 * Core.MIN, T + 60 * Core.MIN);
        u.add(T + 90 * Core.MIN, Quiet.CALM, T + 90 * Core.MIN, T + 90 * Core.MIN);
        is("тиша від відбою", u.since(), T + 90 * Core.MIN);
        u.add(T + 100 * Core.MIN, Quiet.CALM, T + 93 * Core.MIN, T + 100 * Core.MIN);
        is("коротка перерва звʼязку не збиває", u.since(), T + 90 * Core.MIN);
        Quiet.Day y = u.day(T, T + 120 * Core.MIN);
        is("за день", y.calm / Core.MIN + " " + y.alert / Core.MIN + " " + y.unknown / Core.MIN + " " + y.alerts + " " + y.longest / Core.MIN, "83 30 7 1 60");
        u.add(T + 300 * Core.MIN, Quiet.CALM, T + 120 * Core.MIN, T + 300 * Core.MIN);
        is("довга перерва збиває", u.since(), -(T + 300 * Core.MIN));
        is("запис і читання", new Quiet(u.toString()).toString(), u.toString());

        // Свій набір місць
        Core.Post q = new Core.Post(); q.text = "мопед на калинову"; q.at = T;
        is("вимкнене місце", Core.parse(M, q, new HashSet<>()).level, 2);

        // Решта міста мовчки: чужий район не дзвонить, «на Дніпро», свій район і балістика дзвонять
        List<Core.Event> rq = new ArrayList<>(Arrays.asList(ev(M, "Мопед на Перемогу", T)));
        is("чужий район", new Core.Bell().ring(Core.now(Core.audible(rq, true), T, 0), T), 0);
        is("чужий район зі звуком", new Core.Bell().ring(Core.now(Core.audible(rq, false), T, 0), T), 2);
        rq.add(ev(P, "🏍 Реактивний БпЛА курсом на Дніпро.", T - 30_000));
        is("на місто загалом", new Core.Bell().ring(Core.now(Core.audible(rq, true), T, 0), T), 2);
        rq.add(ev(M, "мопед на калинову", T - 60_000));
        is("свій район", new Core.Bell().ring(Core.now(Core.audible(rq, true), T, 0), T), 3);
        is("балістика", new Core.Bell().ring(Core.now(Core.audible(Arrays.asList(ev(M, "❗️ на Дніпро балістика !!", T)), true), T, 0), T), 3);
        Core.Post rp = new Core.Post(); rp.at = T; rp.text = "Мопед на Перемогу, правий берег";
        is("правий берег", Core.parse(M, rp, new HashSet<>(Arrays.asList("perem", "right"))).where, "Перемога");

        // Відбій: дві спокійні відповіді, між ними хоча б 25 секунд
        Core.Clear k = new Core.Clear();
        is("перша спокійна", k.calm(T), false);
        is("за 15 с ще ні", k.calm(T + 15_000), false);
        is("за 30 с відбій", k.calm(T + 30_000), true);
        k.alert();
        is("після нової тривоги знову спочатку", k.calm(T + 45_000), false);

        // Сторінка каналу
        String W = "<div class=\"tgme_widget_message_wrap js-widget_message_wrap\"><div data-post=\"x/%d\"><div class=\"tgme_widget_message_text js-message_text\" dir=\"auto\">%s</div><time datetime=\"2026-12-17T20:00:00+00:00\"></time></div></div>";
        List<Core.Post> pp = Core.posts("<html>" + String.format(W, 7, "мопед<br/>на &quot;Перемогу&quot;") + String.format(W, 9, "два") + "</html>");
        is("пости", pp.size() + " " + pp.get(0).id + " " + pp.get(0).text.replace('\n', '/') + " " + pp.get(1).id + " " + (pp.get(1).at == T), "2 7 мопед/на \"Перемогу\" 9 true");
        is("порожня сторінка", Core.posts("<html></html>").size(), 0);

        // Офіційне
        String S = "[{\"regionId\":\"44\",\"lastUpdate\":\"2026-12-17T19:15:40Z\",\"activeAlerts\":[{\"regionId\":\"44\",\"type\":\"AIR\",\"lastUpdate\":\"2026-12-17T19:15:39Z\",\"activeAlertLevels\":[{\"alertLevel\":\"Yellow\",\"createdAt\":\"2026-12-17T19:15:40.212996Z\"}]}]}]";
        Official o = Official.parse(0, S, 0, T);
        is("siren", o.active + o.level + o.since, "trueyellow" + Instant.parse("2026-12-17T19:15:40.212Z").toEpochMilli());
        is("siren інший район", Official.parse(0, S.replace("\"44\"", "\"43\""), 0, T).active, false);
        is("siren обстріл", Official.parse(0, S.replace("AIR", "ARTILLERY"), 0, T).active, false);
        String K = "{\"states\":{\"Дніпропетровська область\":{\"enabled\":false,\"alert_level\":null,\"districts\":{\"Дніпровський район\":{\"enabled\":true,\"enabled_at\":\"2026-12-17T19:15:40.212Z\",\"alert_level\":\"red\"}}}}}";
        o = Official.parse(1, K, T, T);
        is("klymenko", o.active + o.level, "truered");
        is("klymenko відбій", Official.parse(1, K.replace("true", "false"), 0, T).active, false);
        try { Official.parse(1, K, T, T + 6 * Core.MIN); is("зависле джерело", "прийнято", "відкинуто"); } catch (Exception ok) { }
        try { o.check(1, T + 6 * Core.MIN); is("застигло, хоч каже «не змінилось»", "прийнято", "відкинуто"); } catch (Exception ok) { }
        o = Official.parse(2, "{\"alerts\":[{\"location_title\":\"Дніпровський район\",\"alert_type\":\"air_raid\",\"finished_at\":null,\"started_at\":\"2026-12-17T19:15:40.000Z\"}]}", 0, T);
        is("alerts.in.ua", o.active, true);

        System.out.println(bad == 0 ? "Усі тести пройшли" : "Помилок: " + bad);
        if (bad > 0) System.exit(1);
    }

    static String get(String u) throws Exception {
        URLConnection c = new URL(u).openConnection();
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Tryvoha/1");
        c.setConnectTimeout(15000); c.setReadTimeout(15000);
        try (InputStream in = c.getInputStream()) { return new String(in.readAllBytes(), "UTF-8"); }
    }

    static void live() throws Exception {
        long now = System.currentTimeMillis();
        for (String s : new String[]{Core.PVO, Core.ALERTS, Core.MONITOR}) try {
            List<Core.Post> l = Core.posts(get("https://t.me/s/" + s));
            Core.Post z = l.get(l.size() - 1);
            int n = 0; for (Core.Post p : l) if (Core.parse(s, p, Core.DEFAULT_MINE) != null) n++;
            System.out.println(s + ": " + l.size() + " постів, загроз " + n + ", останній " + (now - z.at) / Core.MIN + " хв тому; перечитування з останнього: "
                    + Core.posts(get("https://t.me/s/" + s + "?after=" + (z.id - 1))).size());
        } catch (Exception e) { System.out.println(s + ": НЕ ПРАЦЮЄ " + e); }
        for (int i = 0; i < 2; i++) try {
            String b = get(Official.URLS[i]);
            Official o = Official.parse(i, b, 0, now);
            System.out.println(Official.NAMES[i] + ": тривога " + o.active + " " + o.level + ", найсвіжіша зміна " + (now - Official.newest(b, now)) / Core.MIN + " хв тому");
        } catch (Exception e) { System.out.println(Official.NAMES[i] + ": НЕ ПРАЦЮЄ " + e); }
    }
}
