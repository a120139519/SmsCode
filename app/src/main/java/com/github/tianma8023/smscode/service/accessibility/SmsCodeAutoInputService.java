package com.github.tianma8023.smscode.service.accessibility;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Telephony;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import com.github.tianma8023.smscode.BuildConfig;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.constant.NotificationConst;
import com.github.tianma8023.smscode.constant.PrefConst;
import com.github.tianma8023.smscode.utils.AccessibilityUtils;
import com.github.tianma8023.smscode.utils.ClipboardUtils;
import com.github.tianma8023.smscode.utils.SPUtils;
import com.github.tianma8023.smscode.utils.ShellUtils;
import com.github.tianma8023.smscode.utils.SmsCodeUtils;
import com.github.tianma8023.smscode.utils.WebIdentifierParser;
import com.github.tianma8023.smscode.utils.XLog;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * An accessibility service that can input SMS code automatically.
 */
public class SmsCodeAutoInputService extends BaseAccessibilityService {

    public static final String ACTION_START_AUTO_INPUT = BuildConfig.APPLICATION_ID + "action.START_AUTO_INPUT";
    public static final String ACTION_STOP_AUTO_INPUT = BuildConfig.APPLICATION_ID + "action.STOP_AUTO_INPUT";

    public static final String EXTRA_KEY_SMS_CODE = "extra_key_sms_code";

    /** 短信中的网页识别码，短信没有提到时为 null */
    public static final String EXTRA_KEY_WEB_IDENTIFIER = "extra_key_web_identifier";

    /** 短信到达后，等待用户打开验证页面的时间 */
    private static final int PAGE_TIMEOUT = 30000;
    private static final int POLL_INTERVAL = 300;
    /** 等待较久后降低读取页面的频率 */
    private static final int SLOW_POLL_DELAY = 6000;
    private static final int SLOW_POLL_INTERVAL = 1000;
    private static final int PROMPT_DELAY = 3000;

    private static final int MAX_FILL_TIMES = 2;
    private static final int FILL_TIMEOUT = 1000;
    private static final int FILL_POLL_INTERVAL = 100;

    private static final int WEB_IDENTIFIER_MISMATCH_TIMEOUT = 6000;
    private static final int WEB_IDENTIFIER_SELECT_TIMEOUT = 3000;

    /** 每收到一条新验证码就加一，使仍在等待页面的旧任务停止 */
    private final AtomicInteger mLatestTaskId = new AtomicInteger();

    private Handler mInnerHandler;

    private class AutoInputControllerReceiver extends BroadcastReceiver {

        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            XLog.d("AutoInputReceiver received: {}", action);
            if (ACTION_START_AUTO_INPUT.equals(action)) {
                String smsCode = intent.getStringExtra(EXTRA_KEY_SMS_CODE);
//                autoInputSmsCode(smsCode);
                ExecutorService threadPool = Executors.newSingleThreadExecutor();
                String webIdentifier = intent.getStringExtra(EXTRA_KEY_WEB_IDENTIFIER);
                threadPool.execute(new AutoInputTask(smsCode, webIdentifier,
                        mLatestTaskId.incrementAndGet()));
            } else if (ACTION_STOP_AUTO_INPUT.equals(action)) {
                String accessSvcName = AccessibilityUtils.getServiceName(SmsCodeAutoInputService.class);
                // 用root的方式关闭无障碍服务
                boolean disabled = ShellUtils.disableAccessibilityService(accessSvcName);
                XLog.d("Accessibility disabled by Root: {}", disabled);
            }
        }
    }

    private AutoInputControllerReceiver mControllerReceiver;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        init();
    }

    private void init() {
        if (mControllerReceiver == null) {
            mControllerReceiver = new AutoInputControllerReceiver();
            IntentFilter intentFilter = new IntentFilter();
            intentFilter.addAction(ACTION_START_AUTO_INPUT);
            intentFilter.addAction(ACTION_STOP_AUTO_INPUT);
            registerReceiver(mControllerReceiver, intentFilter);
        }

        if (mInnerHandler == null) {
            mInnerHandler = new Handler(Looper.getMainLooper());
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onDestroy() {
        if (mControllerReceiver != null) {
            unregisterReceiver(mControllerReceiver);
        }
        super.onDestroy();
    }

    private void autoInputSmsCode(String smsCode, String webIdentifier, int taskId) {
        boolean success = webIdentifier == null
                ? tryToAutoInputSMSCode(smsCode, taskId)
                : tryToAutoInputWithWebIdentifier(smsCode, webIdentifier, taskId);

        if (success) {
            XLog.i("Auto input succeed");
            if (SPUtils.copyToClipboardEnabled(this)
                    && SPUtils.shouldClearClipboard(this)) {
                ClipboardUtils.clearClipboard(this);
            }
        }

        String autoInputMode = SPUtils.getAutoInputMode(this);
        if (PrefConst.AUTO_INPUT_MODE_ROOT.equals(autoInputMode)) {
            Intent stopAutoInput = new Intent();
            stopAutoInput.setAction(ACTION_STOP_AUTO_INPUT);
            sendBroadcast(stopAutoInput);
        }
    }

    /**
     * 寻找验证码输入框并填入。页面可能还没打开或还在载入，所以会等待一段时间。
     *
     * @return 确认已填入则返回true，否则返回false
     */
    private boolean tryToAutoInputSMSCode(String smsCode, int taskId) {
        CodeInputFinder finder = new CodeInputFinder(SmsCodeUtils.getCodeKeywordsPattern(this), smsCode);
        boolean focusFirst = PrefConst.FOCUS_MODE_MANUAL.equals(SPUtils.getFocusMode(this));
        long start = SystemClock.uptimeMillis();
        boolean prompted = false;
        int failedTimes = 0;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            long elapsed = SystemClock.uptimeMillis() - start;
            // 短信刚到时光标所在的数字输入框多半就是要填的，之后才打开的页面则不一定
            List<AccessibilityPageNode> inputs = finder.find(page, focusFirst, elapsed < PROMPT_DELAY);
            if (!inputs.isEmpty()) {
                if (fillCode(inputs, smsCode)) {
                    return true;
                }
                if (++failedTimes >= MAX_FILL_TIMES) {
                    showToast(R.string.auto_input_failed_prompt);
                    return false;
                }
            }

            if (!prompted && inputs.isEmpty() && elapsed > PROMPT_DELAY && finder.isCandidatePage(page)) {
                prompted = true;
                showToast(R.string.auto_input_choose_prompt);
            }
            if (elapsed > PAGE_TIMEOUT) {
                XLog.i("No SMS code input box found");
                return false;
            }
            sleep(elapsed > SLOW_POLL_DELAY ? SLOW_POLL_INTERVAL : POLL_INTERVAL);
        }
        return false;
    }

    /**
     * 填入验证码，并重新读取输入框确认。有些页面要先取得焦点才接受输入，所以失败时会再试一次。
     */
    private boolean fillCode(List<AccessibilityPageNode> inputs, String smsCode) {
        for (int i = 0; i < inputs.size(); i++) {
            AccessibilityPageNode input = inputs.get(i);
            String text = inputs.size() == 1 ? smsCode : smsCode.substring(i, i + 1);
            if (isFilled(input, text)) {
                continue;
            }
            inputText(input.getNodeInfo(), text);
            if (!waitUntilFilled(input, text)) {
                input.getNodeInfo().performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                inputText(input.getNodeInfo(), text);
                if (!waitUntilFilled(input, text)) {
                    XLog.i("SMS code is not accepted by the input box");
                    return false;
                }
            }
        }
        return true;
    }

    private boolean waitUntilFilled(AccessibilityPageNode input, String text) {
        long deadline = SystemClock.uptimeMillis() + FILL_TIMEOUT;
        do {
            sleep(FILL_POLL_INTERVAL);
            if (!input.getNodeInfo().refresh()) {
                return false;
            }
            if (isFilled(input, text)) {
                return true;
            }
        } while (SystemClock.uptimeMillis() < deadline);
        return false;
    }

    private boolean isFilled(AccessibilityPageNode input, String text) {
        // 页面可能自动加上空格或连字符
        String value = input.getValue();
        return value.replaceAll("[\\s-]", "").equals(text)
                // 密码框读不到内容，只能比较长度
                || input.isPassword() && value.length() == text.length() && !value.matches("[A-Za-z0-9]+");
    }

    /**
     * 选中页面上与短信相同的网页识别码，确认选中后才填入验证码。
     * 不提交页面，由用户自己核对并提交。
     *
     * @return 成功输入则返回true，否则返回false
     */
    private boolean tryToAutoInputWithWebIdentifier(String smsCode, String webIdentifier, int taskId) {
        if (WebIdentifierParser.UNKNOWN.equals(webIdentifier)) {
            showPrompt(R.string.web_identifier_unknown_prompt);
            return false;
        }

        WebIdentifierMatcher.Match<AccessibilityPageNode> match = null;
        long start = SystemClock.uptimeMillis();
        long optionsShownTime = 0;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            match = WebIdentifierMatcher.match(page, webIdentifier);
            if (match != null) {
                break;
            }
            long now = SystemClock.uptimeMillis();
            if (!WebIdentifierMatcher.hasRadioButton(page)) {
                optionsShownTime = 0;
            } else if (optionsShownTime == 0) {
                optionsShownTime = now;
            }
            // 页面已有选项却不相符时尽快提醒；页面还没打开时多等一会
            if (optionsShownTime != 0 && now - optionsShownTime > WEB_IDENTIFIER_MISMATCH_TIMEOUT
                    || now - start > PAGE_TIMEOUT) {
                break;
            }
            sleep(now - start > SLOW_POLL_DELAY ? SLOW_POLL_INTERVAL : POLL_INTERVAL);
        }
        if (taskId != mLatestTaskId.get()) {
            return false;
        }
        if (match == null) {
            XLog.i("No option is identical to the web identifier");
            showPrompt(R.string.web_identifier_not_found_prompt);
            return false;
        }

        if (!match.option.isChecked()) {
            match.option.getNodeInfo().performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }

        // 重新读取页面，确认识别码仍然相同并且已选中
        CodeInputFinder finder = new CodeInputFinder(SmsCodeUtils.getCodeKeywordsPattern(this), smsCode);
        long deadline = SystemClock.uptimeMillis() + WEB_IDENTIFIER_SELECT_TIMEOUT;
        while (taskId == mLatestTaskId.get()) {
            match = WebIdentifierMatcher.match(readPage(), webIdentifier);
            if (match != null && match.option.isChecked()) {
                List<AccessibilityPageNode> inputs = finder.findAfterOption(match.nodesAfterOption);
                if (!inputs.isEmpty() && fillCode(inputs, smsCode)) {
                    return true;
                }
            }
            if (SystemClock.uptimeMillis() > deadline) {
                boolean selected = match != null && match.option.isChecked();
                XLog.i("Web identifier selected: {}, but SMS code is not filled", selected);
                showPrompt(selected ? R.string.web_identifier_input_failed_prompt
                        : R.string.web_identifier_select_failed_prompt);
                return false;
            }
            sleep(POLL_INTERVAL);
        }
        return false;
    }

    private List<AccessibilityPageNode> readPage() {
        List<AccessibilityPageNode> nodes = new ArrayList<>();
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && !isIgnoredPackage(root.getPackageName()) && collectPageNodes(root, nodes)) {
                return nodes;
            }
        } catch (Exception e) {
            XLog.e("Error occurs in readPage()", e);
        }
        return new ArrayList<>();
    }

    /**
     * 按页面顺序收集节点。逐个刷新节点，以免读到系统缓存的旧状态。
     *
     * @return 读取期间页面发生变化则返回false
     */
    private boolean collectPageNodes(AccessibilityNodeInfo nodeInfo, List<AccessibilityPageNode> nodes) {
        if (!nodeInfo.refresh()) {
            return false;
        }
        nodes.add(new AccessibilityPageNode(nodeInfo));
        for (int i = 0; i < nodeInfo.getChildCount(); i++) {
            AccessibilityNodeInfo child = nodeInfo.getChild(i);
            if (child != null && !collectPageNodes(child, nodes)) {
                return false;
            }
        }
        return true;
    }

    /** 本应用、系统界面和短信应用不会是要填的页面 */
    private boolean isIgnoredPackage(CharSequence packageName) {
        return packageName == null
                || TextUtils.equals(packageName, getPackageName())
                || TextUtils.equals(packageName, "com.android.systemui")
                || TextUtils.equals(packageName, Telephony.Sms.getDefaultSmsPackage(this));
    }

    private void showToast(int textId) {
        mInnerHandler.post(() -> Toast.makeText(this, textId, Toast.LENGTH_LONG).show());
    }

    private void showPrompt(int textId) {
        showToast(textId);

        // Toast 容易错过，同时发一则会保留的通知
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        String text = getString(textId);
        Notification notification = new NotificationCompat.Builder(this, NotificationConst.CHANNEL_ID_SMSCODE_NOTIFICATION)
                .setSmallIcon(R.drawable.ic_app_icon)
                .setContentTitle(getString(R.string.web_identifier_alert_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setColor(ContextCompat.getColor(this, R.color.ic_launcher_background))
                .build();
        manager.notify(NotificationConst.NOTIFICATION_ID_WEB_IDENTIFIER_ALERT, notification);
    }

    private void sleep(int milliSeconds) {
        try {
            TimeUnit.MILLISECONDS.sleep(milliSeconds);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    private class AutoInputTask implements Runnable {

        private String mSmsCode;

        private String mWebIdentifier;
        private int mTaskId;

        AutoInputTask(String smsCode, String webIdentifier, int taskId) {
            mSmsCode = smsCode;
            mWebIdentifier = webIdentifier;
            mTaskId = taskId;
        }

        @Override
        public void run() {
            Looper.prepare();
            autoInputSmsCode(mSmsCode, mWebIdentifier, mTaskId);
            Looper.loop();
        }
    }
}
