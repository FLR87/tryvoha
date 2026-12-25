package ua.flr.tryvoha;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * Постійна служба: опитує джерела раз на хвилину, а під час тривоги що 15 секунд.
 * Коли тихо, телефон між перевірками спить, і будить його точний будильник. Під час загрози не спить зовсім.
 */
public class Watch extends Service {
    /** Якщо будильник спізнився на стільки, цьому телефону спати між перевірками не довіряємо. */
    private static final long LATE = 45_000;
    private static final Object lock = new Object();
    private static boolean poke;
    private static Watch self;
    private boolean run;
    private Thread loop;
    private PowerManager.WakeLock wake;

    /** Перевірити просто зараз. */
    static void kick() { synchronized (lock) { poke = true; } tick(); }

    /** Прокинутись і глянути, чи не час. false, якщо служба не працює. */
    static boolean tick() {
        synchronized (lock) {
            if (self == null) return false;
            self.wake.acquire();
            lock.notifyAll();
            return true;
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(Engine.STATE, Engine.state(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(Engine.STATE, Engine.state(this));
        if (!Engine.enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        synchronized (lock) {
            if (loop == null) {
                wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tryvoha:watch");
                wake.setReferenceCounted(false);
                wake.acquire();
                run = true;
                self = this;
                loop = new Thread(this::work, "watch");
                loop.start();
            } else lock.notifyAll(); // сторож раз на 10 хвилин: раптом будильник не прийшов
        }
        return START_STICKY;
    }

    private void work() {
        Context c = getApplicationContext();
        while (true) {
            synchronized (lock) { if (!run) return; wake.acquire(); }
            long at = SystemClock.elapsedRealtime(), pause = 30_000;
            try { pause = Engine.round(c); } catch (Throwable e) { Log.e("tryvoha", "коло", e); }
            at += pause;
            synchronized (lock) {
                boolean slept = false;
                if (run && !poke && pause >= 60_000 && at - SystemClock.elapsedRealtime() > 5_000 && nap(c)) try {
                    c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarm(c));
                    slept = true;
                    wake.release();
                } catch (RuntimeException e) { Log.w("tryvoha", "будильник", e); }
                // Годинник wait() стоїть, поки телефон спить, тому чекаємо короткими шматками й щоразу звіряємось.
                for (long left; run && !poke && (left = at - SystemClock.elapsedRealtime()) > 0; )
                    try { lock.wait(Math.min(left, 15_000)); } catch (InterruptedException e) { return; }
                if (!run) return;
                poke = false;
                if (slept) {
                    wake.acquire();
                    c.getSystemService(AlarmManager.class).cancel(alarm(c));
                    if (SystemClock.elapsedRealtime() - at > LATE) distrust(c, SystemClock.elapsedRealtime() - at);
                }
            }
        }
    }

    private static PendingIntent alarm(Context c) {
        return PendingIntent.getBroadcast(c, 2, new Intent(c, Tick.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Чи можна спати між перевірками. Якщо є хоч найменший сумнів, що розбудять вчасно, не спимо, як і раніше. */
    static boolean nap(Context c) {
        return (Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms())
                && c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName())
                && !c.getSystemService(BatteryManager.class).isCharging()
                && System.currentTimeMillis() > Engine.prefs(c).getLong("napBan", 0);
    }

    /** Телефон розбудив запізно: перший раз не спимо 12 годин, далі по два тижні. */
    private static void distrust(Context c, long late) {
        Log.w("tryvoha", "будильник спізнився на " + late / 1000 + " с");
        SharedPreferences p = Engine.prefs(c);
        int n = p.getInt("napLate", 0);
        p.edit().putInt("napLate", n + 1).putLong("napBan", System.currentTimeMillis() + (n == 0 ? 12 : 14 * 24) * 60 * Core.MIN).apply();
    }

    @Override public void onDestroy() {
        synchronized (lock) {
            run = false;
            if (self == this) self = null;
            lock.notifyAll();
            if (wake != null && wake.isHeld()) wake.release();
        }
        getSystemService(AlarmManager.class).cancel(alarm(this));
        Engine.stopped();
        super.onDestroy();
    }
}
