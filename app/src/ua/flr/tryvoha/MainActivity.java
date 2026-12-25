package ua.flr.tryvoha;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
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
