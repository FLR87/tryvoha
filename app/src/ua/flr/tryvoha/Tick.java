package ua.flr.tryvoha;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Будильник між перевірками: телефон поспав хвилину, час глянути джерела. */
public class Tick extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { if (!Watch.tick()) Engine.start(c.getApplicationContext()); }
}
