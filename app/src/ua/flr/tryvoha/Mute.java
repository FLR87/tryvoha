package ua.flr.tryvoha;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Кнопка «Замутити» у сповіщенні. Закрита для інших застосунків: ніхто, крім нас, не вимкне звук. */
public class Mute extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Engine.setMute(c.getApplicationContext(), "on".equals(i.getAction())); }
}
