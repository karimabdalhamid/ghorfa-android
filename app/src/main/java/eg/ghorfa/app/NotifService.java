package eg.ghorfa.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * خدمة خلفية بتسأل السيرفر كل شوية عن ردود جديدة، وبتطلّع إشعار أندرويد
 * حتى لو الأبلكيشن مقفول. مفيش أي مفاتيح مدفوعة: مفتاح قراءة فقط في secrets.xml.
 */
public class NotifService extends Service {

    static final String CH_SERVICE = "ghorfa_service";
    static final String CH_REPLIES = "ghorfa_replies";
    static final int SERVICE_ID = 7;
    static final long POLL_MS = 30000L;

    private Handler handler;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private long lastTs = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences sp = getSharedPreferences("ghorfa", MODE_PRIVATE);
        lastTs = sp.getLong("last_ts", System.currentTimeMillis() - 60000L);
        createChannels();
        startForeground(SERVICE_ID, serviceNotification());
        handler = new Handler(Looper.getMainLooper());
        handler.post(poller);
    }

    private final Runnable poller = new Runnable() {
        @Override public void run() {
            poll();
            if (handler != null) handler.postDelayed(this, POLL_MS);
        }
    };

    private void createChannels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel svc = new NotificationChannel(CH_SERVICE, "خدمة الغرفة", NotificationManager.IMPORTANCE_MIN);
        svc.setShowBadge(false);
        nm.createNotificationChannel(svc);

        NotificationChannel rep = new NotificationChannel(CH_REPLIES, "ردود المساعدين", NotificationManager.IMPORTANCE_HIGH);
        rep.setShowBadge(true);
        nm.createNotificationChannel(rep);
    }

    private PendingIntent openApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(this, 0, i, flags);
    }

    private Notification serviceNotification() {
        return new NotificationCompat.Builder(this, CH_SERVICE)
                .setContentTitle("غرفة كريم")
                .setContentText("مستنية ردود المساعدين")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(openApp())
                .build();
    }

    private void showReply(String who, String text, int seq) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH_REPLIES)
                .setContentTitle(who + " بعت لك")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(openApp());
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(100 + (seq % 50), b.build());
    }

    private void poll() {
        if (!busy.compareAndSet(false, true)) return;
        final String key = getString(R.string.notif_key);
        if (key == null || key.length() < 8) { busy.set(false); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection c = null;
                try {
                    String url = "https://ghorfa-eg.pages.dev/api/notifs?nkey=" + URLEncoder.encode(key, "UTF-8")
                            + "&after=" + lastTs + "&limit=5";
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(15000);
                    c.setRequestProperty("Accept", "application/json");
                    int code = c.getResponseCode();
                    if (code != 200) return;
                    BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    r.close();
                    JSONObject o = new JSONObject(sb.toString());
                    JSONArray arr = o.optJSONArray("notifs");
                    if (arr == null) return;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject n = arr.getJSONObject(i);
                        long ts = n.optLong("ts", 0);
                        String who = n.optString("who", "مساعد");
                        String text = n.optString("text", "");
                        if (ts > lastTs) lastTs = ts;
                        if (text.length() > 0) showReply(who, text, i);
                    }
                    getSharedPreferences("ghorfa", MODE_PRIVATE).edit().putLong("last_ts", lastTs).apply();
                } catch (Exception ignored) {
                } finally {
                    if (c != null) c.disconnect();
                    busy.set(false);
                }
            }
        }).start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null) handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
