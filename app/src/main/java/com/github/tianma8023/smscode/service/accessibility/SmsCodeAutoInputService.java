package com.github.tianma8023.smscode.service.accessibility;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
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

import androidx.annotation.RequiresApi;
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

    private static final int AUTO_INPUT_MAX_TRY_TIMES = 3;

    private static final int WEB_IDENTIFIER_POLL_INTERVAL = 300;
    private static final int WEB_IDENTIFIER_FIND_TIMEOUT = 6000;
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
                ? tryToAutoInputSMSCode(smsCode)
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
     * 尝试自动输入短信验证码
     * @param smsCode SMS code
     * @return 成功输入则返回true，否则返回false
     */
    private boolean tryToAutoInputSMSCode(String smsCode) {
        boolean success = false;
        String focusMode = SPUtils.getFocusMode(this);
        boolean isRootAutoInputMode =
                PrefConst.AUTO_INPUT_MODE_ROOT.equals(SPUtils.getAutoInputMode(this));
        if (PrefConst.FOCUS_MODE_AUTO.equals(focusMode)) {
            // focus mode: auto focus
            for (int i = 0; i < AUTO_INPUT_MAX_TRY_TIMES; i++) {
                success = tryToAutoInputByAutoFocus(smsCode);
                if (success) {
                    break;
                }
                sleep(100);
            }

            if (!success && SPUtils.manualFocusIfFailedEnabled(this)) {
                XLog.d("Auto focus failed, transfer to manual focus");
                final int secs = 3;
                mInnerHandler.post(() -> {
                    String text = getString(R.string.auto_focus_failed_prompt, secs);
                    Toast.makeText(SmsCodeAutoInputService.this, text, Toast.LENGTH_LONG).show();
                });
                sleep(secs * 1000);
                success = tryToAutoInputByManualFocus(smsCode, isRootAutoInputMode);
            }
        } else {
            // focus mode: manual focus
            for (int i = 0; i < AUTO_INPUT_MAX_TRY_TIMES; i++) {
                success = tryToAutoInputByManualFocus(smsCode, isRootAutoInputMode);
                if (success) {
                    break;
                }
                sleep(100);
            }
        }
        return success;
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
        long deadline = SystemClock.uptimeMillis() + WEB_IDENTIFIER_FIND_TIMEOUT;
        while (taskId == mLatestTaskId.get()) {
            match = WebIdentifierMatcher.match(readPage(), webIdentifier);
            if (match != null || SystemClock.uptimeMillis() > deadline) {
                break;
            }
            sleep(WEB_IDENTIFIER_POLL_INTERVAL);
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
        deadline = SystemClock.uptimeMillis() + WEB_IDENTIFIER_SELECT_TIMEOUT;
        while (taskId == mLatestTaskId.get()) {
            match = WebIdentifierMatcher.match(readPage(), webIdentifier);
            if (match != null && match.option.isChecked() && match.input != null) {
                if (inputText(match.input.getNodeInfo(), smsCode)) {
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
            sleep(WEB_IDENTIFIER_POLL_INTERVAL);
        }
        return false;
    }

    private List<AccessibilityPageNode> readPage() {
        List<AccessibilityPageNode> nodes = new ArrayList<>();
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && collectPageNodes(root, nodes)) {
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
        nodes.add(new AccessibilityPageNode(this, nodeInfo));
        for (int i = 0; i < nodeInfo.getChildCount(); i++) {
            AccessibilityNodeInfo child = nodeInfo.getChild(i);
            if (child != null && !collectPageNodes(child, nodes)) {
                return false;
            }
        }
        return true;
    }

    private void showPrompt(int textId) {
        mInnerHandler.post(() -> Toast.makeText(this, textId, Toast.LENGTH_LONG).show());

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

    /**
     * 手动对焦下的尝试自动输入
     * @param smsCode SMS code
     * @return 成功输入则返回true，否则返回false
     */
    private boolean tryToAutoInputByManualFocus(String smsCode, boolean isRootAutoInputMode) {
        if (isRootAutoInputMode){
            return ShellUtils.inputText(smsCode);
        } else {
            AccessibilityNodeInfo focusedNodeInfo = findFocusNodeInfo();
            if (focusedNodeInfo != null && focusedNodeInfo.isEditable()) {
                inputText(focusedNodeInfo, smsCode);
                return true;
            }
            return false;
        }
    }

    /**
     * 获取当前输入焦点控件
     * @return 当前输入焦点,获取失败返回null
     */
    private AccessibilityNodeInfo findFocusNodeInfo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        } else {
            AccessibilityNodeInfo rootNodeInfo = getRootInActiveWindow();
            if (rootNodeInfo == null) {
                XLog.d("rootNodeInfo is null");
                return null;
            }
            return rootNodeInfo.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
    }

    /**
     * 自动对焦下的尝试自动输入
     * @param smsCode SMS code
     * @return 成功输入则返回true，否则返回false
     */
    private boolean tryToAutoInputByAutoFocus(String smsCode) {
        AccessibilityNodeInfo rootNodeInfo = getRootInActiveWindow();
        if (rootNodeInfo == null) {
            XLog.d("rootNodeInfo is null");
            return false;
        }
        try {
            List<AccessibilityNodeInfo> editTextNodes = new ArrayList<>();
            traverse(rootNodeInfo, editTextNodes);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                return autoInputSinceOreo(editTextNodes, smsCode);
            } else {
                return autoInputBeforeOreo(editTextNodes, smsCode);
            }
        } catch (Exception e) {
            XLog.e("Error occurs in traverse()", e);
        }
        return false;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private boolean autoInputSinceOreo(List<AccessibilityNodeInfo> editTextNodes, String smsCode) {
        // 判断有没有验证码输入框
        // Android O 起可以通过getHintText获取EditText的hint内容
        for (AccessibilityNodeInfo nodeInfo : editTextNodes) {
            if (nodeInfo.isFocusable()) {
                CharSequence hintSequence = nodeInfo.getHintText();
                if (hintSequence == null) {
                    continue;
                }
                String hint = hintSequence.toString();

                boolean flag = SmsCodeUtils.containsCodeKeywords(getApplicationContext(), hint);
                if (flag) {
                    // 模拟输入
                    inputText(nodeInfo, smsCode);
                    XLog.d("SMS code EditText found!");
                    return true;
                }
            }
        }

        // 但是在Android O 上WebView中的EditText，没办法通过 getHintText 获取hint内容
        // 所以需要通过 getText 进一步判断
        for (AccessibilityNodeInfo nodeInfo : editTextNodes) {
            if (nodeInfo.isFocusable()) {
                CharSequence text = nodeInfo.getText();
                if (text == null) {
                    continue;
                }
                String hintOrText = text.toString();

                boolean flag = SmsCodeUtils.containsCodeKeywords(getApplicationContext(), hintOrText);
                if (flag) {
                    // 模拟输入
                    inputText(nodeInfo, smsCode);
                    XLog.d("SMS code EditText found!");
                    return true;
                }
            }
        }

        if (editTextNodes.size() == 1) { // 只有一个EditText节点
            XLog.d("Have 1 EditText node");
            AccessibilityNodeInfo smsCodeNode = editTextNodes.get(0);
            inputText(smsCodeNode, smsCode);
            return true;
        } else if (editTextNodes.size() == 2) { // 有两个EditText (一个是电话号码,一个是验证码输入框)
            XLog.d("Have 2 EditText nodes");
            AccessibilityNodeInfo phoneNumberNode = editTextNodes.get(0);
            AccessibilityNodeInfo smsCodeNode = editTextNodes.get(1);
            CharSequence pnHintSequence = phoneNumberNode.getHintText();
            if (!TextUtils.isEmpty(pnHintSequence)) {
                if (SmsCodeUtils.containsPhoneNumberKeywords(pnHintSequence.toString())) {
                    inputText(smsCodeNode, smsCode);
                    return true;
                }
            }
            CharSequence pnTextSequence = phoneNumberNode.getText();
            if (!TextUtils.isEmpty(pnTextSequence)) {
                if (SmsCodeUtils.isPossiblePhoneNumber(pnTextSequence.toString())) {
                    inputText(smsCodeNode, smsCode);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean autoInputBeforeOreo(List<AccessibilityNodeInfo> editTextNodes, String smsCode) {
        // 判断有没有验证码输入框
        for (AccessibilityNodeInfo nodeInfo : editTextNodes) {
            if (nodeInfo.isFocusable()) {
                CharSequence text = nodeInfo.getText();
                if (text == null) {
                    continue;
                }
                String hintOrText = text.toString();

                boolean flag = SmsCodeUtils.containsCodeKeywords(getApplicationContext(), hintOrText);
                if (flag) {
                    // 模拟输入
                    inputText(nodeInfo, smsCode);
                    XLog.d("SMS code EditText found!");
                    return true;
                }
            }
        }

        if (editTextNodes.size() == 1) { // 只有一个EditText节点
            XLog.d("Have 1 EditText node");
            AccessibilityNodeInfo smsCodeNode = editTextNodes.get(0);
            inputText(smsCodeNode, smsCode);
            return true;
        } else if (editTextNodes.size() == 2) { // 有两个EditText (一个是电话号码,一个是验证码输入框)
            XLog.d("Have 2 EditText nodes");
            AccessibilityNodeInfo phoneNumberNode = editTextNodes.get(0);
            AccessibilityNodeInfo smsCodeNode = editTextNodes.get(1);
            CharSequence pnTextSequence = phoneNumberNode.getText();
            if (!TextUtils.isEmpty(pnTextSequence)) {
                if (SmsCodeUtils.isPossiblePhoneNumber(pnTextSequence.toString())) {
                    inputText(smsCodeNode, smsCode);
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 遍历以当前 nodeInfo 为根节点的节点树，将EditText节点存储在editTextNodes中
     *
     * @param nodeInfo      current root node
     * @param editTextNodes store EditText nodes.
     */
    private void traverse(AccessibilityNodeInfo nodeInfo,
                          List<AccessibilityNodeInfo> editTextNodes) {
        if (nodeInfo.getChildCount() == 0) { // 叶子节点
            handleLeafNodeInfo(nodeInfo, editTextNodes);
        } else {
            for (int i = 0; i < nodeInfo.getChildCount(); i++) {
                AccessibilityNodeInfo childNodeInfo = nodeInfo.getChild(i);
                if (childNodeInfo != null) {
                    traverse(childNodeInfo, editTextNodes);
                }
            }
        }
    }

    /**
     * 处理叶节点，返回是否找到该输入验证码的EditText
     *
     * @param nodeInfo      nodeInfo
     * @param editTextNodes editTextNodes
     */
    private void handleLeafNodeInfo(AccessibilityNodeInfo nodeInfo,
                                    List<AccessibilityNodeInfo> editTextNodes) {
        try {
            Class<?> clz = Class.forName(nodeInfo.getClassName().toString());
            XLog.d("class={}, text={}",
                    nodeInfo.getClassName().toString(),
                    nodeInfo.getText());
            if (EditText.class.isAssignableFrom(clz)) { // is EditText
                editTextNodes.add(nodeInfo);
            }
        } catch (ClassNotFoundException e) {
            // ignore
        }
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
