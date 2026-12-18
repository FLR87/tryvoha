package ua.flr.tryvoha;

import java.util.ArrayList;
import java.util.List;

/** Облік тиші: коли була офіційна тривога, коли ні, а коли ми просто не знали. Рядок «час:стан;час:стан». */
final class Quiet {
    static final int CALM = 0, ALERT = 1, UNKNOWN = 2;
    private static final long GAP = 10 * Core.MIN, KEEP = 8 * 24 * 60 * Core.MIN;

    final List<long[]> log = new ArrayList<>();

    Quiet(String s) {
        for (String x : s.split(";")) {
            String[] f = x.split(":");
            if (f.length == 2) log.add(new long[]{Long.parseLong(f[0]), Long.parseLong(f[1])});
        }
    }

    @Override public String toString() {
        StringBuilder b = new StringBuilder();
        for (long[] x : log) b.append(x[0]).append(':').append(x[1]).append(';');
        return b.toString();
    }

    /** @param beat коли востаннє точно знали стан. Довша перерва стає «невідомо», а не тишею. */
    void add(long at, int state, long beat, long now) {
        if (beat > 0 && now - beat > 4 * Core.MIN && !log.isEmpty() && last()[1] != UNKNOWN) put(beat, UNKNOWN);
        put(at, state);
        while (log.size() > 1 && log.get(1)[0] < now - KEEP) log.remove(0);
    }

    private void put(long at, int state) {
        if (!log.isEmpty()) {
            if (last()[1] == state) return;
            at = Math.max(at, last()[0]);
            if (at == last()[0]) log.remove(log.size() - 1);
            if (!log.isEmpty() && last()[1] == state) return;
        }
        log.add(new long[]{at, state});
    }

    private long[] last() { return log.get(log.size() - 1); }

    /** Відколи триває теперішній стан. Від'ємне число: точного початку не бачили, було щонайменше стільки. */
    long since() {
        if (log.isEmpty() || last()[1] == UNKNOWN) return 0;
        int i = log.size() - 1;
        long st = last()[1];
        while (i >= 2 && log.get(i - 1)[1] == UNKNOWN && log.get(i - 2)[1] == st && log.get(i)[0] - log.get(i - 1)[0] <= GAP) i -= 2;
        boolean exact = i > 0 && log.get(i - 1)[1] != UNKNOWN;
        return exact ? log.get(i)[0] : -log.get(i)[0];
    }

    static final class Day { long calm, alert, unknown, longest; int alerts; final List<long[]> parts = new ArrayList<>(); }

    Day day(long from, long to) {
        Day d = new Day();
        long run = 0;
        if (log.isEmpty() || log.get(0)[0] > from) part(d, from, log.isEmpty() ? to : Math.min(to, log.get(0)[0]), UNKNOWN);
        for (int i = 0; i < log.size(); i++) {
            long a = Math.max(from, log.get(i)[0]), b = Math.min(to, i + 1 < log.size() ? log.get(i + 1)[0] : to);
            if (b <= a) continue;
            int s = (int) log.get(i)[1];
            part(d, a, b, s);
            if (s == ALERT) d.alerts++;
            run = s == CALM ? run + b - a : 0;
            d.longest = Math.max(d.longest, run);
        }
        return d;
    }

    private static void part(Day d, long a, long b, int s) {
        if (b <= a) return;
        d.parts.add(new long[]{a, b, s});
        if (s == CALM) d.calm += b - a; else if (s == ALERT) d.alert += b - a; else d.unknown += b - a;
    }

    static String len(long ms) {
        long m = ms / Core.MIN;
        return m < 60 ? m + " хв" : m / 60 + " год" + (m % 60 == 0 ? "" : " " + m % 60 + " хв");
    }

    static String text(Day d) {
        String s = "Без тривоги: " + len(d.calm) + ". З тривогою: " + len(d.alert) + ". Тривог: " + d.alerts + ". Найдовша тиша: " + len(d.longest) + ".";
        return d.unknown > 15 * Core.MIN ? s + " Без даних: " + len(d.unknown) + "." : s;
    }
}
