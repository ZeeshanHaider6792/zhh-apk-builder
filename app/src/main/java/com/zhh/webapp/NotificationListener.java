package com.zhh.webapp;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

public class NotificationListener extends NotificationListenerService {
    private static final String TAG = "ZHHNotifyListener";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (!AppConfig.NOTIFICATION_LISTENER) return;
        Log.d(TAG, "Posted: " + sbn.getPackageName());
    }

    @Override
    public void onListenerConnected() {
        Log.d(TAG, "Listener connected");
    }
}
