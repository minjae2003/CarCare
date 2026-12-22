package com.carcare.app.notify;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.carcare.app.MainActivity;
import com.carcare.app.R;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 교체 알림 도우미: 알림 채널, 알림 띄우기, 알림 켜기·끄기, 같은 소모품 반복 알림 막기, 받은 알림 기록.
 * 설정과 기록은 휴대폰 안 SharedPreferences("carcare_notify")에 저장한다.
 */
public final class NotificationHelper {

    public static final String CHANNEL_ID = "replace_reminder";

    /** 알림을 눌렀을 때 홈 화면에서 고를 차량 */
    public static final String EXTRA_VEHICLE_ID = "openVehicleId";

    /** 같은 소모품은 7일에 한 번만 알린다 (서버 CooldownDays와 같음) */
    public static final int COOLDOWN_DAYS = 7;

    private static final String PREFS = "carcare_notify";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_LAST_PREFIX = "last_";
    private static final int MAX_HISTORY = 50;

    private static final Gson GSON = new Gson();

    private NotificationHelper() { }

    /** 받은 알림 1건 (알림 화면의 목록) */
    public static class HistoryEntry {
        public long time;
        public int vehicleId;
        public String title;
        public List<String> lines;
    }

    // =====================================================================
    // 채널 (Android 8 이상은 채널이 있어야 알림이 뜬다)
    // =====================================================================

    public static void ensureChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "소모품 교체 알림",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("교체 시기가 다가온 소모품을 알려드려요.");
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }

    /** 휴대폰 설정에서 이 앱의 알림이 켜져 있는지 */
    public static boolean systemAllowed(Context context) {
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    // =====================================================================
    // 알림 띄우기
    // =====================================================================

    /** 차량 1대에 알릴 소모품들을 알림 1개로 묶어서 띄운다 */
    public static void show(Context context, int vehicleId, String nickname, List<String> lines) {
        ensureChannel(context);

        Intent open = new Intent(context, MainActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pending = PendingIntent.getActivity(context, vehicleId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = nickname + " 소모품 알림";
        String text = lines.size() == 1 ? lines.get(0) : lines.get(0) + " 외 " + (lines.size() - 1) + "건";

        NotificationCompat.InboxStyle inbox = new NotificationCompat.InboxStyle();
        for (String line : lines) inbox.addLine(line);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(inbox)
                .setNumber(lines.size())
                .setContentIntent(pending)
                .setAutoCancel(true);

        if (systemAllowed(context)) {
            // 차량마다 알림 1개 (같은 차량 알림은 새 내용으로 바뀐다)
            NotificationManagerCompat.from(context).notify(vehicleId, builder.build());
        }
        addHistory(context, vehicleId, title, lines);
    }

    // =====================================================================
    // 설정, 반복 알림 막기
    // =====================================================================

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 앱 안의 "교체 알림 받기" 설정 (기본 켜짐) */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** 최근 7일 안에 이 소모품을 알렸는지 */
    public static boolean recentlyNotified(Context context, int vehicleItemId) {
        long last = prefs(context).getLong(KEY_LAST_PREFIX + vehicleItemId, 0);
        return System.currentTimeMillis() - last < TimeUnit.DAYS.toMillis(COOLDOWN_DAYS);
    }

    public static void markNotified(Context context, int vehicleItemId) {
        prefs(context).edit().putLong(KEY_LAST_PREFIX + vehicleItemId, System.currentTimeMillis()).apply();
    }

    // =====================================================================
    // 받은 알림 기록
    // =====================================================================

    public static synchronized List<HistoryEntry> history(Context context) {
        String json = prefs(context).getString(KEY_HISTORY, null);
        if (json == null) return new ArrayList<>();
        try {
            List<HistoryEntry> list = GSON.fromJson(json, new TypeToken<List<HistoryEntry>>() { }.getType());
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private static synchronized void addHistory(Context context, int vehicleId, String title, List<String> lines) {
        List<HistoryEntry> list = history(context);
        HistoryEntry e = new HistoryEntry();
        e.time = System.currentTimeMillis();
        e.vehicleId = vehicleId;
        e.title = title;
        e.lines = new ArrayList<>(lines);
        list.add(0, e);   // 최근 것이 위로
        while (list.size() > MAX_HISTORY) list.remove(list.size() - 1);
        prefs(context).edit().putString(KEY_HISTORY, GSON.toJson(list)).apply();
    }

    /** 로그아웃·계정 변경 때 설정과 기록을 지우고 떠 있는 알림도 없앤다 */
    public static void clear(Context context) {
        prefs(context).edit().clear().apply();
        NotificationManagerCompat.from(context).cancelAll();
    }
}
