package ua.flr.tryvoha;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Піднімає службу після перезавантаження, оновлення і за сторожовим будильником. */
public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Engine.start(c.getApplicationContext()); }
}
