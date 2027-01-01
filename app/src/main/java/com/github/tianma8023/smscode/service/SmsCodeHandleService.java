package com.github.tianma8023.smscode.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.provider.Telephony;
import android.text.TextUtils;
import android.widget.Toast;

import com.github.tianma8023.smscode.BuildConfig;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.constant.NotificationConst;
import com.github.tianma8023.smscode.constant.PrefConst;
import com.github.tianma8023.smscode.db.DBManager;
import com.github.tianma8023.smscode.entity.SmsCodeRule;
import com.github.tianma8023.smscode.entity.SmsMsg;
import com.github.tianma8023.smscode.service.accessibility.SmsCodeAutoInputService;
import com.github.tianma8023.smscode.utils.ClipboardUtils;
import com.github.tianma8023.smscode.utils.SPUtils;
import com.github.tianma8023.smscode.utils.RecentCodes;
import com.github.tianma8023.smscode.utils.SmsCodeUtils;
import com.github.tianma8023.smscode.utils.SmsRuleParser;
import com.github.tianma8023.smscode.utils.XLog;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import androidx.annotation.IntDef;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;


/**
 * 处理验证码的Service
 */
public class SmsCodeHandleService extends Service {

    private static final String SERVICE_NAME = "SmsCodeHandleService";

    public static final String EXTRA_KEY_SMS_MESSAGE_DATA = "key_sms_message_data";

    /** 验证码已经从 Email 通知中解析出来，不是短信 */
    public static final String EXTRA_KEY_FROM_EMAIL = "key_from_email";

    public static final String ACTION_STOP_HANDLE_SERVICE = BuildConfig.APPLICATION_ID + "action.STOP_HANDLE_SERVICE";

    private static final int MSG_COPY_TO_CLIPBOARD = 0;
    private static final int MSG_SHOW_TOAST = 1;
    private static final int MSG_DELETE_SMS = 2;
    private static final int MSG_MARK_AS_READ = 3;
    private static final int MSG_RECORD_SMS_MSG = 4;
    private static final int MSG_SHOW_CODE_NOTIFICATION = 7;
    private static final int MSG_CANCEL_NOTIFICATION = 8;
    private static final int MSG_QUIT_QUEUE = 9;
    private static final int MSG_WAIT_FOR_QUIT = 10;

    private static final RecentCodes sRecentCodes = new RecentCodes();

    private AtomicInteger mPreQuitQueueCount;
    private static final int DEFAULT_QUIT_COUNT = 0;


    private static final int OP_DELETE = 0;
    private static final int OP_MARK_AS_READ = 1;

    @IntDef({OP_DELETE, OP_MARK_AS_READ})
    @interface SmsOp {
    }

    private volatile Handler uiHandler;
    private volatile Handler workerHandler;

    public SmsCodeHandleService() {
    }

    @Override
    public void onCreate() {
        super.onCreate();

        HandlerThread workerThread = new HandlerThread(SERVICE_NAME);
        workerThread.start();

        uiHandler = new WorkerHandler(Looper.getMainLooper());
        workerHandler = new WorkerHandler(workerThread.getLooper());

        mPreQuitQueueCount = new AtomicInteger(DEFAULT_QUIT_COUNT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Show a notification for the foreground service.
            Notification notification = new NotificationCompat.Builder(this, NotificationConst.CHANNEL_ID_FOREGROUND_SERVICE)
                    .setSmallIcon(R.drawable.ic_app_icon)
                    .setLargeIcon(BitmapFactory.decodeResource(getResources(), R.drawable.ic_app_icon))
                    .setWhen(System.currentTimeMillis())
                    .setContentText(getString(R.string.foreground_notification_title))
                    .setAutoCancel(true)
                    .setColor(getColor(R.color.ic_launcher_background))
                    .build();
            startForeground(NotificationConst.NOTIFICATION_ID_FOREGROUND_SVC, notification);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean success = false;
        if (intent != null && intent.hasExtra(EXTRA_KEY_SMS_MESSAGE_DATA)) {
            SmsMsg smsMsg = intent.getParcelableExtra(EXTRA_KEY_SMS_MESSAGE_DATA);
            success = doWork(smsMsg, intent.getBooleanExtra(EXTRA_KEY_FROM_EMAIL, false));
        }
        if (success) {
            waitForQuit(200);
        } else {
            waitForQuit(0);
        }
        return START_NOT_STICKY;
    }

    private boolean doWork(SmsMsg smsMsg, boolean fromEmail) {
        if (!SPUtils.isEnable(this)) {
            XLog.i("SmsCode disabled, exiting");
            return false;
        }

        String sender = smsMsg.getSender();
        String msgBody = smsMsg.getBody();
        long date = smsMsg.getDate();

        if (TextUtils.isEmpty(msgBody)) {
            return false;
        }
        List<SmsCodeRule> rules = DBManager.get(this).queryAllSmsCodeRules();
        String smsCode = fromEmail ? smsMsg.getSmsCode() : SmsCodeUtils.parseSmsCode(this, rules, msgBody);

        if (TextUtils.isEmpty(smsCode)) { // Not SMS code msg.
            return false;
        }

        // 同一条短信可能同时从广播和短信数据库读到，内容不同的短信则都要处理
        if (sRecentCodes.isDuplicate(sender, smsCode, date)) {
            XLog.d("Duplicate SMS, exiting");
            return false;
        }

        // 日志会写入文件，不记录短信内容和验证码
        XLog.i("SMS code found");
        smsMsg.setSmsCode(smsCode);
        smsMsg.setCompany(SmsCodeUtils.parseCompany(msgBody));

        // 是否启用自动输入
        boolean autoInputEnabled = SPUtils.autoInputCodeEnabled(this);

        // 是否需要复制到剪切板
        if (SPUtils.copyToClipboardEnabled(this)) {
            Message copyMsg = uiHandler.obtainMessage(MSG_COPY_TO_CLIPBOARD, smsCode);
            uiHandler.sendMessage(copyMsg);
        }

        // 是否显示Toast
        if (SPUtils.showToast(this)) {
            Message toastMsg = uiHandler.obtainMessage(MSG_SHOW_TOAST, smsCode);
            uiHandler.sendMessage(toastMsg);
        }

        // 是否自动输入
        if (autoInputEnabled) {
            SmsCodeAutoInputService.start(this, smsCode,
                    SmsRuleParser.parseWebIdentifier(rules, msgBody), fromEmail);
        }

        // 是否显示通知
        if (SPUtils.showCodeNotification(this)) {
            Message notificationMsg = workerHandler.obtainMessage(MSG_SHOW_CODE_NOTIFICATION, smsMsg);
            workerHandler.sendMessage(notificationMsg);
        }

        // 是否记录验证码短信
        if (SPUtils.recordSmsCodeEnabled(this)) {
            Message recordMsg = workerHandler.obtainMessage(MSG_RECORD_SMS_MSG, smsMsg);
            workerHandler.sendMessage(recordMsg);
        }

        if (fromEmail) {
            // 以下只适用于短信
            return true;
        }

        // 是否删除验证码短信NotificationController
        if (SPUtils.deleteSmsEnabled(this)) {
            Message deleteMsg = workerHandler.obtainMessage(MSG_DELETE_SMS, smsMsg);
            mPreQuitQueueCount.getAndIncrement();
            workerHandler.sendMessageDelayed(deleteMsg, 100);
        } else {
            // 是否标记验证码短信为已读
            if (SPUtils.markAsReadEnabled(this)) {
                // mark sms as read
                Message markMsg = workerHandler.obtainMessage(MSG_MARK_AS_READ, smsMsg);
                mPreQuitQueueCount.getAndIncrement();
                workerHandler.sendMessageDelayed(markMsg, 100);
            }
        }

        // 是否拦截验证码短信通知
        if (SPUtils.blockNotificationEnabled(this)) {
            NotificationMonitorService.blockSmsNotification(smsMsg);
        }

        return true;
    }

    private void waitForQuit(long delay) {
        mPreQuitQueueCount.getAndIncrement();
        workerHandler.sendEmptyMessageDelayed(MSG_WAIT_FOR_QUIT, delay);
    }

    private class WorkerHandler extends Handler {
        WorkerHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case MSG_COPY_TO_CLIPBOARD: {
                    copyToClipboard((String) msg.obj);
                    break;
                }
                case MSG_SHOW_TOAST: {
                    showToast((String) msg.obj);
                    break;
                }
                case MSG_DELETE_SMS: {
                    SmsMsg smsMsg = (SmsMsg) msg.obj;
                    deleteSms(smsMsg.getSender(), smsMsg.getBody());
                    handlePreQuitQueue();
                    break;
                }
                case MSG_MARK_AS_READ: {
                    SmsMsg smsMsg = (SmsMsg) msg.obj;
                    markSmsAsRead(smsMsg.getSender(), smsMsg.getBody());
                    handlePreQuitQueue();
                    break;
                }
                case MSG_RECORD_SMS_MSG: {
                    recordSmsMsg((SmsMsg) msg.obj);
                    break;
                }
                case MSG_SHOW_CODE_NOTIFICATION: {
                    showCodeNotification((SmsMsg) msg.obj);
                    break;
                }
                case MSG_CANCEL_NOTIFICATION: {
                    cancelNotification((Integer) msg.obj);
                    handlePreQuitQueue();
                    break;
                }
                case MSG_WAIT_FOR_QUIT: {
                    handlePreQuitQueue();
                    break;
                }
                case MSG_QUIT_QUEUE: {
                    quit();
                    break;
                }
                default:
                    throw new IllegalArgumentException("Unsupported msg type");
            }
        }
    }

    private void copyToClipboard(String smsCode) {
        ClipboardUtils.copyToClipboard(this, smsCode);
    }

    private void showToast(String smsCode) {
        String text = this.getString(R.string.cur_verification_code, smsCode);
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void markSmsAsRead(String sender, String body) {
        operateSms(sender, body, OP_MARK_AS_READ);
    }

    private void deleteSms(String sender, String body) {
        operateSms(sender, body, OP_DELETE);
    }

    /**
     * Handle sms according to its operation
     */
    private void operateSms(String sender, String body, @SmsOp int smsOp) {
        Cursor cursor = null;
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS)
                    != PackageManager.PERMISSION_GRANTED) {
                XLog.e("Don't have permission to read/write sms");
                return;
            }
            String[] projection = new String[]{
                    Telephony.Sms._ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.READ,
                    Telephony.Sms.DATE
            };
            // 查看最近5条短信
            String sortOrder = Telephony.Sms.DATE + " desc limit 5";
            Uri uri = Telephony.Sms.CONTENT_URI;
            cursor = this.getContentResolver().query(uri, projection, null, null, sortOrder);
            if (cursor == null)
                return;
            while (cursor.moveToNext()) {
                String curAddress = cursor.getString(cursor.getColumnIndex(Telephony.Sms.ADDRESS));
                int curRead = cursor.getInt(cursor.getColumnIndex(Telephony.Sms.READ));
                String curBody = cursor.getString(cursor.getColumnIndex(Telephony.Sms.BODY));
                if (curAddress.equals(sender) && curRead == 0 && curBody.startsWith(body)) {
                    String smsMessageId = cursor.getString(cursor.getColumnIndex(Telephony.Sms._ID));
                    String where = Telephony.Sms._ID + " = ?";
                    String[] selectionArgs = new String[]{smsMessageId};
                    if (smsOp == OP_DELETE) {
                        int rows = getContentResolver().delete(uri, where, selectionArgs);
                        if (rows > 0) {
                            XLog.i("Delete sms succeed");
                            break;
                        }
                    } else if (smsOp == OP_MARK_AS_READ) {
                        ContentValues values = new ContentValues();
                        values.put(Telephony.Sms.READ, true);
                        int rows = this.getContentResolver().update(uri, values, where, selectionArgs);
                        if (rows > 0) {
                            XLog.i("Mark as read succeed");
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            if (smsOp == OP_MARK_AS_READ) {
                XLog.e("Mark as read failed: ", e);
            } else if (smsOp == OP_DELETE) {
                XLog.e("Delete sms failed: ", e);
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private void recordSmsMsg(SmsMsg smsMsg) {
        try {
            DBManager dm = DBManager.get(this);
            dm.addSmsMsg(smsMsg);
            XLog.d("Add SMS message record succeed");

            dm.removeOutdatedSmsMsg(PrefConst.MAX_SMS_RECORDS_COUNT_DEFAULT);
        } catch (Exception e) {
            XLog.e("Add SMS message record failed", e);
        }
    }

    private void showCodeNotification(SmsMsg smsMsg) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null)
            return;

        String company = smsMsg.getCompany();
        String smsCode = smsMsg.getSmsCode();
        String title = TextUtils.isEmpty(company) ? smsMsg.getSender() : company;
        String content = getString(R.string.code_notification_content, smsCode);
        // 在电脑上验证时，方便用户对照网页上的识别码
        String identifier = SmsRuleParser.parseWebIdentifier(
                DBManager.get(this).queryAllSmsCodeRules(), smsMsg.getBody());
        if (!TextUtils.isEmpty(identifier)) {
            content += getString(R.string.code_notification_identifier, identifier);
        }

        int notificationId = smsMsg.hashCode();

        Intent copyCodeIntent = CopyCodeService.createCopyCodeIntent(this, smsCode);
        // 每条通知用不同的请求码，否则点旧通知会复制到新的验证码
        PendingIntent contentIntent = PendingIntent.getService(this,
                notificationId,
                copyCodeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT);

        Intent stopServiceIntent = new Intent(ACTION_STOP_HANDLE_SERVICE).setPackage(getPackageName());
        PendingIntent deleteIntent = PendingIntent.getBroadcast(this,
                0, stopServiceIntent, PendingIntent.FLAG_UPDATE_CURRENT);

        Notification notification = new NotificationCompat.Builder(this, NotificationConst.CHANNEL_ID_SMSCODE_NOTIFICATION)
                .setSmallIcon(R.drawable.ic_app_icon)
                .setLargeIcon(BitmapFactory.decodeResource(getResources(), R.drawable.ic_app_icon))
                .setWhen(System.currentTimeMillis())
                .setContentTitle(title)
                .setContentText(content)
                .setContentIntent(contentIntent)
                .setDeleteIntent(deleteIntent)
                .setAutoCancel(true)
                .setColor(ContextCompat.getColor(this, R.color.ic_launcher_background))
                .setGroup(NotificationConst.GROUP_KEY_SMSCODE_NOTIFICATION)
                .build();

        manager.notify(notificationId, notification);

        // 是否自动清除验证码通知
        if (SPUtils.autoCancelCodeNotification(this)) {
            if (mCommandReceiver == null) {
                mCommandReceiver = new CommandReceiver();
                mCommandReceiver.register(this);
            }

            Message cancelNotifyMsg = workerHandler
                    .obtainMessage(MSG_CANCEL_NOTIFICATION, notificationId);
            int retentionTime = SPUtils.getNotificationRetentionTime(this) * 1000;
            mPreQuitQueueCount.getAndIncrement();
            workerHandler.sendMessageDelayed(cancelNotifyMsg, retentionTime);
        }
    }

    private void cancelNotification(int notificationId) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        manager.cancel(notificationId);
    }

    private void handlePreQuitQueue() {
        mPreQuitQueueCount.decrementAndGet();
        if (mPreQuitQueueCount.get() <= DEFAULT_QUIT_COUNT) {
            // 结束Looper
            workerHandler.sendEmptyMessage(MSG_QUIT_QUEUE);
        }
    }

    private void quit() {
        if (workerHandler != null) {
            workerHandler.getLooper().quitSafely();
            XLog.d("Worker thread quit");
        }
        if (mCommandReceiver != null) {
            mCommandReceiver.unregister(this);
        }
        stopSelf();
    }

    private CommandReceiver mCommandReceiver = null;

    private class CommandReceiver extends BroadcastReceiver {

        void register(Context context) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_STOP_HANDLE_SERVICE);
            context.registerReceiver(mCommandReceiver, filter);
        }

        void unregister(Context context) {
            context.unregisterReceiver(this);
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            XLog.d("CommandReceiver received: {}", action);
            if (ACTION_STOP_HANDLE_SERVICE.equals(action)) {
                handlePreQuitQueue();
            }
        }
    }
}
