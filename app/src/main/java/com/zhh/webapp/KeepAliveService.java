package com.zhh.webapp;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

public class KeepAliveService extends Service {
    private static final String CHANNEL_AUDIO = "zhh_bg_silent_channel";
    private static final String CHANNEL_SHARING = "filepulse_sharing_channel";
    private static final int NOTIF_ID = 1001;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels();
        acquireLocks();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean isFilePulse = AppConfig.FILE_PULSE_BRIDGE
                || (intent != null && intent.getBooleanExtra("filepulse_mode", false));

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        Notification notif;
        if (isFilePulse) {
            notif = new NotificationCompat.Builder(this, CHANNEL_SHARING)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("Sharing Active — Tap to open or stop")
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentIntent(pi)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setOngoing(true)
                    .setSilent(true)
                    .build();
        } else {
            notif = new NotificationCompat.Builder(this, CHANNEL_AUDIO)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("Background audio active")
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setSilent(true)
                    .setOngoing(true)
                    .setShowWhen(false)
                    .build();
        }

        if (Build.VERSION.SDK_INT >= 34) {
            int fgType;
            if (isFilePulse) {
            notif = new NotificationCompat.Builder(this, CHANNEL_SHARING)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("Sharing Active — Tap to open or stop")
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentIntent(pi)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setOngoing(true)
                    .setSilent(true)
                    .build();
        } else {
                fgType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    fgType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                }
            }
            startForeground(NOTIF_ID, notif, fgType);
        } else {
            startForeground(NOTIF_ID, notif);
        }
        return START_STICKY;
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;

            NotificationChannel chAudio = new NotificationChannel(
                    CHANNEL_AUDIO, "Background Audio", NotificationManager.IMPORTANCE_MIN);
            chAudio.setSound(null, null);
            chAudio.enableVibration(false);
            chAudio.setShowBadge(false);
            chAudio.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
            nm.createNotificationChannel(chAudio);

            NotificationChannel chShare = new NotificationChannel(
                    CHANNEL_SHARING, "File Sharing Status", NotificationManager.IMPORTANCE_LOW);
            chShare.setSound(null, null);
            chShare.enableVibration(false);
            chShare.setShowBadge(false);
            nm.createNotificationChannel(chShare);
        }
    }

    private void acquireLocks() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, getPackageName() + ":KeepAlive");
                wakeLock.acquire();
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wifiLock == null) {
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, getPackageName() + ":WifiAlive");
                wifiLock.acquire();
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onDestroy() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
