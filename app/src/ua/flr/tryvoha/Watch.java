package ua.flr.tryvoha;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

/** Постійна служба: опитує джерела раз на хвилину, а під час тривоги щопівхвилини. */
public class Watch extends Service {
    private static final Object lock = new Object();
    private static boolean poke;
    private volatile boolean run;
    private Thread loop;
    private PowerManager.WakeLock wake;

    static void kick() { synchronized (lock) { poke = true; lock.notifyAll(); } }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(Engine.STATE, Engine.state(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(Engine.STATE, Engine.state(this));
        if (!Engine.enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        if (loop == null) {
            // Без цього телефон засинає й опитування йде раз на кілька хвилин. Ціна: трохи батареї.
            wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tryvoha:watch");
            wake.acquire();
            run = true;
            loop = new Thread(this::work, "watch");
            loop.start();
        }
        return START_STICKY;
    }

    private void work() {
        Context c = getApplicationContext();
        while (run) {
            long t = System.currentTimeMillis(), pause = 30_000;
            try { pause = Engine.round(c); } catch (Throwable e) { Log.e("tryvoha", "коло", e); }
            synchronized (lock) {
                long left = t + pause - System.currentTimeMillis();
                if (run && !poke && left > 0) try { lock.wait(left); } catch (InterruptedException e) { return; }
                poke = false;
            }
        }
    }

    @Override public void onDestroy() {
        run = false;
        kick();
        if (wake != null && wake.isHeld()) wake.release();
        Engine.stopped();
        super.onDestroy();
    }
}
