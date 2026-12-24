package local.farmclaude.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;

import java.util.HashMap;
import java.util.Map;

/**
 * Kekalkan proses app (dan WebView di dalamnya) hidup semasa di latar, dan urus semua
 * notifikasi. Tak guna wake lock.
 */
public class KeepAliveService extends Service {
    static final String EXTRA_ACCOUNT = "akaun";

    private static final String STOP = "local.farmclaude.android.HENTI";
    private static final String REPOST = "local.farmclaude.android.PAPAR_SEMULA";
    private static final String CHANNEL = "latar";
    private static final String DONE_CHANNEL = "siap";
    private static final String GROUP = "farmclaude";
    private static final int SERVICE_ID = 1;
    private static final int SUMMARY_ID = 2;
    private static final int ACCOUNT_ID = 3; // dibezakan dengan tag = id akaun
    // Kalau proses dibunuh, notifikasi "sedang menjawab" tak tersangkut selamanya.
    private static final long BUSY_TIMEOUT_MS = 30 * 60 * 1000;

    /** false selepas "Henti", supaya notifikasi akaun tak muncul semula sendiri. */
    private static boolean running;
    /** Akaun yang sedang menjawab (id -> nama), untuk papar semula notifikasi yang dileret. */
    private static final Map<String, String> busyNames = new HashMap<>();

    /** Panggil hanya bila app sedang di depan; Android 12+ tolak permulaan dari latar. */
    static void start(Context context) {
        try {
            context.startForegroundService(new Intent(context, KeepAliveService.class));
            running = true;
        } catch (IllegalStateException | SecurityException e) {
            // Sistem tak benarkan sekarang; app tetap jalan tanpa ciri latar.
        }
    }

    static void stop(Context context) {
        running = false;
        busyNames.clear();
        context.stopService(new Intent(context, KeepAliveService.class));
    }

    static void showBusy(Context context, Accounts.Account account) {
        if (!running) return;
        busyNames.put(account.id, account.name);
        postBusy(context, account.id, account.name);
    }

    private static void postBusy(Context context, String id, String name) {
        // Android 14+ benarkan notifikasi berterusan dileret; deleteIntent memaparkannya semula.
        PendingIntent again = PendingIntent.getService(context, 0,
                new Intent(context, KeepAliveService.class).setAction(REPOST)
                        .setData(Uri.parse("farmclaude://papar/" + id)).putExtra(EXTRA_ACCOUNT, id),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = accountBuilder(context, id)
                .setContentTitle(name + ": Claude sedang menjawab")
                .setProgress(0, 0, true)
                .setOngoing(true)
                .setDeleteIntent(again)
                .setTimeoutAfter(BUSY_TIMEOUT_MS)
                .build();
        manager(context).notify(id, ACCOUNT_ID, notification);
    }

    static void showDone(Context context, Accounts.Account account) {
        busyNames.remove(account.id);
        if (!running) return;
        NotificationChannel done = new NotificationChannel(DONE_CHANNEL, "Jawapan selesai",
                NotificationManager.IMPORTANCE_DEFAULT);
        manager(context).createNotificationChannel(done);
        Notification notification = accountBuilder(context, account.id)
                .setChannelId(DONE_CHANNEL)
                // Bukan "berjaya": Stop dan ralat pun menamatkan jawapan.
                .setContentTitle(account.name + ": selesai menjawab")
                .setAutoCancel(true)
                .build();
        manager(context).notify(account.id, ACCOUNT_ID, notification);
    }

    static void clear(Context context, String accountId) {
        busyNames.remove(accountId);
        manager(context).cancel(accountId, ACCOUNT_ID);
    }

    /** Buang notifikasi lama yang tertinggal daripada proses sebelum ini. */
    static void clearStale(Context context) {
        if (!running) manager(context).cancelAll();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            shutDown();
            return START_NOT_STICKY;
        }
        if (intent != null && REPOST.equals(intent.getAction())) {
            String id = intent.getStringExtra(EXTRA_ACCOUNT);
            String name = busyNames.get(id);
            if (running && name != null) postBusy(this, id, name);
            if (!running) stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        Notification notification = serviceNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(SERVICE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(SERVICE_ID, notification);
        }
        manager(this).notify(SUMMARY_ID, builder(this)
                .setContentTitle("farmclaude")
                .setGroupSummary(true)
                .setContentIntent(openService())
                .build());
        // Kalau proses dibunuh, WebView pun hilang, jadi jangan hidupkan semula notifikasi kosong.
        return START_NOT_STICKY;
    }

    /** App dibuang dari recents. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        shutDown();
    }

    @Override
    public void onDestroy() {
        manager(this).cancelAll();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void shutDown() {
        running = false;
        busyNames.clear();
        stopForeground(STOP_FOREGROUND_REMOVE);
        manager(this).cancelAll();
        stopSelf();
    }

    private static NotificationManager manager(Context context) {
        return context.getSystemService(NotificationManager.class);
    }

    private static Notification.Builder builder(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Berjalan di latar",
                NotificationManager.IMPORTANCE_LOW); // LOW = tiada bunyi atau getaran
        channel.setShowBadge(false);
        manager(context).createNotificationChannel(channel);
        return new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ikon_notis)
                .setGroup(GROUP)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
    }

    /** Tekan notifikasi akaun = buka app terus pada akaun itu. */
    private static Notification.Builder accountBuilder(Context context, String accountId) {
        Intent open = new Intent(context, MainActivity.class)
                // data unik supaya setiap akaun dapat PendingIntent sendiri
                .setData(Uri.parse("farmclaude://akaun/" + accountId))
                .putExtra(EXTRA_ACCOUNT, accountId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return builder(context).setContentIntent(PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    /** Sama macam tekan ikon app: bawa task sedia ada ke depan. */
    private PendingIntent openService() {
        Intent open = new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification serviceNotification() {
        PendingIntent halt = PendingIntent.getService(this, 0,
                new Intent(this, KeepAliveService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = builder(this)
                .setContentTitle("farmclaude sedang berjalan")
                .setContentIntent(openService())
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ikon_notis), "Henti", halt).build());
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }
}
