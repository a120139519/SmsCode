package com.github.tianma8023.smscode.service;

import android.app.Notification;
import android.os.SystemClock;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import com.github.tianma8023.smscode.entity.SmsMsg;
import com.github.tianma8023.smscode.utils.XLog;

/**
 * Notification Listener Service
 */
public class NotificationMonitorService extends NotificationListenerService {

    /** 短信应用可能稍后才发出通知，在这段时间内都要拦截 */
    private static final long BLOCK_TIMEOUT = 10000;
    private static final long MAX_TIME_DIFF = 3000;

    private static volatile NotificationMonitorService sInstance;

    private SmsMsg mSmsMsg;
    private long mBlockDeadline;

    /**
     * 拦截指定短信的通知，没有开启通知使用权时不做任何事
     */
    public static void blockSmsNotification(SmsMsg smsMsg) {
        NotificationMonitorService service = sInstance;
        if (service != null) {
            service.block(smsMsg);
        }
    }

    private synchronized void block(SmsMsg smsMsg) {
        mSmsMsg = smsMsg;
        mBlockDeadline = SystemClock.elapsedRealtime() + BLOCK_TIMEOUT;
        performCancelNotification();
    }

    @Override
    public void onListenerConnected() {
        sInstance = this;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        performCancelNotification();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
    }

    @Override
    public void onListenerDisconnected() {
        sInstance = null;
    }

    /**
     * Try to cancel code message notification
     */
    private synchronized void performCancelNotification() {
        if (mSmsMsg == null) {
            return;
        }
        if (SystemClock.elapsedRealtime() > mBlockDeadline) {
            mSmsMsg = null;
            return;
        }

        String defaultSmsPkg = Telephony.Sms.getDefaultSmsPackage(this);
        if (TextUtils.isEmpty(defaultSmsPkg)) {
            return;
        }

        String sender = mSmsMsg.getSender();
        String smsCode = mSmsMsg.getSmsCode();
        String smsBody = mSmsMsg.getBody();

        StatusBarNotification[] sbnArr;
        try {
            sbnArr = getActiveNotifications();
        } catch (Exception e) {
            // fix bug:
            // RuntimeException Failed to unparcel Bitmap.
            XLog.e("Failed to get active notifications", e);
            return;
        }
        for (StatusBarNotification sbn : sbnArr) {
            // 同一发件人以前的通知不算
            if (defaultSmsPkg.equals(sbn.getPackageName())
                    && sbn.getPostTime() > mSmsMsg.getDate() - MAX_TIME_DIFF) {
                Notification notification = sbn.getNotification();

                CharSequence title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence text = notification.extras.getCharSequence(Notification.EXTRA_TEXT);

                boolean hit = false;

                if (title != null && !TextUtils.isEmpty(sender) && title.toString().contains(sender)) {
                    hit = true;
                } else if (text != null && (text.equals(smsBody) || text.toString().contains(smsCode))) {
                    hit = true;
                }

                if (hit) {
                    cancelNotification(sbn.getKey());
                    mSmsMsg = null;
                    XLog.i("Block sms notification succeed");
                    break;
                }
            }
        }
    }
}
