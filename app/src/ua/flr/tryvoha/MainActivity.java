package ua.flr.tryvoha;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Engine.channels(this);
        web = new WebView(this);
        web.setBackgroundColor(0xff101315);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!HOST.equals(r.getUrl().getHost())) return null;
                try {
                    if ("/index.html".equals(r.getUrl().getPath())) return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                    if ("/map.js".equals(r.getUrl().getPath())) return new WebResourceResponse("text/javascript", "utf-8", getAssets().open("map.js"));
                } catch (IOException ignored) { }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                open(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "App");
        setContentView(web);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
        Engine.start(getApplicationContext());
        Watch.kick();
        web.evaluateJavascript("window.draw&&draw()", null);
    }

    @Override protected void onPause() { web.onPause(); super.onPause(); }

    // web.onPause() не спиняє таймерів сторінки: без цього вона перемальовувала б себе кожні 3 секунди й у згорнутому застосунку.
    @Override protected void onStart() { super.onStart(); web.resumeTimers(); }
    @Override protected void onStop() { web.pauseTimers(); super.onStop(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }

    // ---- Де людина. Питаємо один раз, приблизно, і координати нікуди не пишемо: сторінка вибирає райони й забуває їх. ----

    private static final int WHERE = 2;

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] got) {
        super.onRequestPermissionsResult(code, names, got);
        if (code == WHERE) { if (got.length > 0 && got[0] == PackageManager.PERMISSION_GRANTED) find(); else located(null, "denied"); }
    }

    private void located(Location l, String err) {
        if (!isDestroyed()) web.evaluateJavascript("located(" + (l == null ? "null,null" : l.getLongitude() + "," + l.getLatitude()) + ",'" + err + "')", null);
    }

    /** Останнє відоме місце, якщо йому менше години. */
    private static Location known(LocationManager m, String p) {
        try {
            Location x = m.getLastKnownLocation(p);
            return x != null && System.currentTimeMillis() - x.getTime() < 60 * Core.MIN ? x : null;
        } catch (RuntimeException e) { return null; }
    }

    /** Спершу вишки й Wi-Fi: супутники в місті глушать і підміняють. */
    @SuppressWarnings("deprecation")
    private void find() {
        LocationManager m = getSystemService(LocationManager.class);
        String from = null;
        for (String s : new String[]{"fused", "network"}) if (m.getAllProviders().contains(s) && m.isProviderEnabled(s)) from = s;
        if (from == null) { located(null, "off"); return; }
        final String p = from;
        Location now = known(m, p);
        if (now != null) { located(now, ""); return; } // телефон і так знає, де він: чекати нема чого
        final boolean[] done = {false};
        LocationListener l = new LocationListener() {
            @Override public void onLocationChanged(Location x) { if (!done[0]) { done[0] = true; located(x, ""); } }
            // До Android 11 ці три методи обовʼязкові.
            @Override public void onStatusChanged(String s, int i, Bundle b) { }
            @Override public void onProviderEnabled(String s) { }
            @Override public void onProviderDisabled(String s) { }
        };
        try {
            m.requestSingleUpdate(p, l, Looper.getMainLooper());
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (done[0]) return;
                done[0] = true;
                try {
                    m.removeUpdates(l);
                    Location x = known(m, p);
                    located(x, x == null ? "none" : "");
                } catch (RuntimeException e) { located(null, "none"); }
            }, 15_000);
        } catch (RuntimeException e) { located(null, "none"); }
    }

    private void open(Intent i) { try { startActivity(i); } catch (Exception ignored) { } }

    private final class Bridge {
        private final Context c = getApplicationContext();

        @JavascriptInterface public String get() {
            try {
                return Engine.json(c).put("notif", getSystemService(NotificationManager.class).areNotificationsEnabled())
                        .put("battery", getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()))
                        .put("volume", getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM))
                        .put("version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName).toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface public void enable(boolean on) {
            Engine.prefs(c).edit().putBoolean("enabled", on).commit();
            if (on) Engine.start(c); else c.stopService(new Intent(c, Watch.class));
        }

        @JavascriptInterface public void mine(String json) {
            try {
                Set<String> s = new HashSet<>();
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
                Engine.prefs(c).edit().putStringSet("mine", s).commit();
            } catch (Exception e) { return; }
            Engine.reset();
            Watch.kick();
        }

        @JavascriptInterface public void locate() {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) find();
                else requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, WHERE);
            });
        }

        /** Картку «Де ти живеш?» закрито: більше сама не вискакує. */
        @JavascriptInterface public void asked() { Engine.prefs(c).edit().putBoolean("asked2", true).commit(); }

        /** Решта міста: мовчки чи звичайним звуком. */
        @JavascriptInterface public void rest(boolean quiet) { Engine.prefs(c).edit().putBoolean("restQuiet", quiet).commit(); Watch.kick(); }

        @JavascriptInterface public void mute(boolean on) { Engine.setMute(c, on); }

        /** Тиха година на стільки хвилин. 0 знімає ту, що триває, щоденну теж, але тільки сьогоднішню. */
        @JavascriptInterface public void hush(int min) {
            long now = System.currentTimeMillis();
            SharedPreferences.Editor e = Engine.prefs(c).edit();
            if (min > 0) e.putLong("hush", now + Math.min(min, 180) * Core.MIN);
            else {
                e.putLong("hush", 0).commit();
                long end = Engine.hush(c, now);
                e = Engine.prefs(c).edit().putLong("hushSkip", end);
            }
            e.commit();
            Watch.kick();
        }

        @JavascriptInterface public void daily(boolean on, int from, int to) {
            if (from < 0 || from > 1439 || to < 0 || to > 1439) return;
            Engine.prefs(c).edit().putBoolean("hushDaily", on).putInt("hushFrom", from).putInt("hushTo", to).putLong("hushSkip", 0).commit();
            Watch.kick();
        }

        @JavascriptInterface public void token(String t) {
            Engine.prefs(c).edit().putString("token", t.trim()).commit();
            Engine.token();
            Watch.kick();
        }

        @JavascriptInterface public void test(boolean loud) {
            if (loud) Engine.show(c, Engine.LOUD, "Перевірка гучного звуку", "Так звучить загроза твоєму району або балістика.", System.currentTimeMillis());
            else Engine.show(c, Engine.CITY, "Перевірка звичайного звуку", "Так звучить загроза місту.", System.currentTimeMillis());
        }

        @JavascriptInterface public void notif() {
            runOnUiThread(() -> {
                SharedPreferences p = Engine.prefs(c);
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && (!p.getBoolean("asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                    p.edit().putBoolean("asked", true).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } else open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            });
        }

        @JavascriptInterface public void battery() {
            runOnUiThread(() -> open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))));
        }

        @JavascriptInterface public void sound() { runOnUiThread(() -> open(new Intent(Settings.ACTION_SOUND_SETTINGS))); }
    }
}
