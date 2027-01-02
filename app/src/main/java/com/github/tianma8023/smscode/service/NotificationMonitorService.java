package com.github.tianma8023.smscode.service;

import android.app.Notification;
import android.content.Intent;
import android.content.res.Resources;
import android.os.SystemClock;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import com.github.tianma8023.smscode.entity.FillRecord;
import com.github.tianma8023.smscode.entity.SmsMsg;
import com.github.tianma8023.smscode.service.accessibility.SmsCodeAutoInputService;
import com.github.tianma8023.smscode.utils.EmailCodeParser;
import com.github.tianma8023.smscode.utils.FillHistory;
import com.github.tianma8023.smscode.utils.SPUtils;
import com.github.tianma8023.smscode.utils.XLog;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import androidx.core.content.ContextCompat;

/**
 * Notification Listener Service
 */
public class NotificationMonitorService extends NotificationListenerService {

    /** 短信应用可能稍后才发出通知，在这段时间内都要拦截 */
    private static final long BLOCK_TIMEOUT = 10000;
    private static final long MAX_TIME_DIFF = 3000;

    /** 太旧的邮件不处理，例如刚同步到的旧邮件 */
    private static final long MAX_EMAIL_AGE = 15 * 60 * 1000;
    private static final int MAX_HANDLED_EMAILS = 50;

    /** 没有把通知标为 Email 类别的邮件应用 */
    private static final Set<String> EMAIL_PACKAGES = new HashSet<>(Arrays.asList(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
            "com.samsung.android.email.provider", "ch.protonmail.android", "com.readdle.spark",
            "net.thunderbird.android", "com.fsck.k9", "com.netease.mail", "com.tencent.androidqqmail"));

    /** Android 15 以上隐藏含验证码的通知时显示的文字 */
    private static final Set<String> HIDDEN_TEXTS = new HashSet<>(Arrays.asList(
            "Sensitive notification content hidden", "已隐藏敏感通知内容", "系統已隱藏含有私密資訊的通知內容"));

    private static volatile NotificationMonitorService sInstance;

    private SmsMsg mSmsMsg;
    private long mBlockDeadline;

    /** 已处理过的邮件。邮件应用收到新邮件时，常把旧邮件的通知再发一次 */
    private final Set<String> mHandledEmails = new LinkedHashSet<>();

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
        try {
            readEmailCode(sbn);
        } catch (Exception e) {
            // 通知可能含有无法读取的内容
            XLog.e("Failed to read email notification", e);
        }
    }

    private void readEmailCode(StatusBarNotification sbn) {
        if (!SPUtils.readEmailCodeEnabled(this) || !SPUtils.isEnable(this)) {
            return;
        }
        Notification notification = sbn.getNotification();
        if (!EMAIL_PACKAGES.contains(sbn.getPackageName())
                && !Notification.CATEGORY_EMAIL.equals(notification.category)
                || getPackageName().equals(sbn.getPackageName())
                || (notification.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT)) != 0) {
            return;
        }
        long date = notification.when > 0 ? notification.when : sbn.getPostTime();
        if (System.currentTimeMillis() - date > MAX_EMAIL_AGE) {
            return;
        }

        String title = getText(notification, Notification.EXTRA_TITLE);
        String text = getText(notification, Notification.EXTRA_TEXT);
        String bigText = getText(notification, Notification.EXTRA_BIG_TEXT);
        if (isHidden(text)) {
            if (isNewEmail(sbn.getKey() + "\n" + date)) {
                XLog.i("Email notification is hidden by system");
                SPUtils.setEmailHidden(this, true);
                FillHistory.addRecord(this, new FillRecord(System.currentTimeMillis(),
                        FillRecord.Result.EMAIL_HIDDEN, sbn.getPackageName(), "", true));
            }
            return;
        }
        // 主旨有时只出现在其中一个
        String body = bigText.contains(text) ? bigText : text + "\n" + bigText;
        String content = EmailCodeParser.normalize(title + "\n" + body);
        String code = FillHistory.findEmailCode(this, title, content);
        if (code.isEmpty()) {
            EmailCodeParser.Result result = EmailCodeParser.find(title, content);
            if (!result.certain) {
                if ((result.codeSeen || result.related) && isNewEmail(sbn.getPackageName() + "\n" + title + "\n" + date)) {
                    XLog.i("Email may contain a code");
                    SmsCodeAutoInputService.watchEmail(this, title, content, result);
                }
                return;
            }
            code = result.code;
        }
        if (!isNewEmail(sbn.getPackageName() + "\n" + code + "\n" + date)) {
            return;
        }
        XLog.i("Email code found");
        SPUtils.setEmailHidden(this, false);

        SmsMsg msg = new SmsMsg();
        msg.setSender(title);
        msg.setBody(body);
        msg.setDate(date);
        msg.setSmsCode(code);
        Intent intent = new Intent(this, SmsCodeHandleService.class);
        intent.putExtra(SmsCodeHandleService.EXTRA_KEY_SMS_MESSAGE_DATA, msg);
        intent.putExtra(SmsCodeHandleService.EXTRA_KEY_FROM_EMAIL, true);
        ContextCompat.startForegroundService(this, intent);
    }

    private boolean isNewEmail(String key) {
        if (!mHandledEmails.add(key)) {
            return false;
        }
        if (mHandledEmails.size() > MAX_HANDLED_EMAILS) {
            mHandledEmails.remove(mHandledEmails.iterator().next());
        }
        return true;
    }

    private static boolean isHidden(String text) {
        if (HIDDEN_TEXTS.contains(text)) {
            return true;
        }
        int id = Resources.getSystem().getIdentifier("redacted_notification_message", "string", "android");
        return id != 0 && Resources.getSystem().getString(id).equals(text);
    }

    private static String getText(Notification notification, String key) {
        CharSequence text = notification.extras.getCharSequence(key);
        return text == null ? "" : text.toString();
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
