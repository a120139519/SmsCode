package com.github.tianma8023.smscode.service.accessibility;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Notification;
import android.app.NotificationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Telephony;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.constant.NotificationConst;
import com.github.tianma8023.smscode.constant.PrefConst;
import com.github.tianma8023.smscode.utils.ClipboardUtils;
import com.github.tianma8023.smscode.utils.SPUtils;
import com.github.tianma8023.smscode.utils.SmsCodeUtils;
import com.github.tianma8023.smscode.utils.WebIdentifierParser;
import com.github.tianma8023.smscode.utils.XLog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * An accessibility service that can input SMS code automatically.
 */
public class SmsCodeAutoInputService extends BaseAccessibilityService {

    /** 短信到达后，等待用户打开验证页面的时间 */
    private static final int PAGE_TIMEOUT = 30000;
    /** 页面有变化时会立即重新读取，这里是没收到变化通知时的间隔 */
    private static final int POLL_INTERVAL = 1000;
    /** 两次读取之间至少相隔的时间，避免动画等连续变化时读得太频繁 */
    private static final int MIN_READ_INTERVAL = 100;
    /** 等待较久后降低读取页面的频率 */
    private static final int SLOW_READ_DELAY = 6000;
    private static final int SLOW_READ_INTERVAL = 300;
    /** 没有自动填入时，等待用户自己输入验证码的时间，用来记住正确的输入框 */
    private static final int LEARN_TIMEOUT = 120000;

    /** 等待验证码页面时才需要的事件 */
    private static final int PAGE_EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            | AccessibilityEvent.TYPE_WINDOWS_CHANGED
            | AccessibilityEvent.TYPE_VIEW_FOCUSED
            | AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;

    /** 各浏览器地址栏的 id */
    private static final Set<String> ADDRESS_BAR_IDS = new HashSet<>(Arrays.asList(
            "url_bar", "location_bar_edit_text", "mozac_browser_toolbar_url_view", "url_field", "omnibarTextInput"));
    private static final int PROMPT_DELAY = 3000;

    private static final int MAX_FILL_TIMES = 2;
    private static final int FILL_TIMEOUT = 1000;
    private static final int FILL_POLL_INTERVAL = 100;

    private static final int WEB_IDENTIFIER_MISMATCH_TIMEOUT = 6000;
    private static final int WEB_IDENTIFIER_SELECT_TIMEOUT = 3000;

    /** 每收到一条新验证码就加一，使仍在等待页面的旧任务停止 */
    private final AtomicInteger mLatestTaskId = new AtomicInteger();

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    private Handler mInnerHandler;

    private final Object mPageLock = new Object();
    private boolean mPageChanged;

    /** 最近一次读取的页面所属的应用和网站 */
    private String mPagePackage = "";
    private String mPageSite = "";

    private static volatile SmsCodeAutoInputService sInstance;

    /**
     * 开始自动输入，无障碍服务没有开启时不做任何事
     *
     * @param webIdentifier 短信中的网页识别码，短信没有提到时为 null
     */
    public static void start(String smsCode, String webIdentifier) {
        SmsCodeAutoInputService service = sInstance;
        if (service == null) {
            XLog.i("Accessibility service is not running");
            return;
        }
        int taskId = service.mLatestTaskId.incrementAndGet();
        service.wakeUp();
        try {
            service.mExecutor.execute(() -> service.autoInputSmsCode(smsCode, webIdentifier, taskId));
        } catch (RejectedExecutionException e) {
            XLog.i("Accessibility service is stopping");
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        mInnerHandler = new Handler(Looper.getMainLooper());
        setPageEventsEnabled(false);
        sInstance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        wakeUp();
    }

    /** 让等待中的任务立即继续 */
    private void wakeUp() {
        synchronized (mPageLock) {
            mPageChanged = true;
            mPageLock.notifyAll();
        }
    }

    @Override
    public void onDestroy() {
        sInstance = null;
        // 让仍在等待页面的任务停止
        mLatestTaskId.incrementAndGet();
        wakeUp();
        mExecutor.shutdown();
        super.onDestroy();
    }

    /**
     * 平时不接收任何事件，等待验证码页面时才接收，以节省电量
     */
    private void setPageEventsEnabled(boolean enabled) {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            return;
        }
        info.eventTypes = enabled ? PAGE_EVENTS : 0;
        info.notificationTimeout = MIN_READ_INTERVAL;
        setServiceInfo(info);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // 使用节点缓存时，系统仍会为了更新缓存而发送事件
            setCacheEnabled(enabled);
        }
    }

    /**
     * 等到页面有变化或超过指定时间
     *
     * @param elapsed 已经等了多久
     */
    private void waitForPageChange(int timeout, long elapsed) {
        long deadline = SystemClock.uptimeMillis() + timeout;
        sleep(elapsed > SLOW_READ_DELAY ? SLOW_READ_INTERVAL : MIN_READ_INTERVAL);
        synchronized (mPageLock) {
            long remaining;
            while (!mPageChanged && (remaining = deadline - SystemClock.uptimeMillis()) > 0) {
                try {
                    mPageLock.wait(remaining);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void autoInputSmsCode(String smsCode, String webIdentifier, int taskId) {
        if (taskId != mLatestTaskId.get()) {
            return;
        }
        boolean success;
        setPageEventsEnabled(true);
        try {
            success = webIdentifier == null
                    ? tryToAutoInputSMSCode(smsCode, taskId)
                    : tryToAutoInputWithWebIdentifier(smsCode, webIdentifier, taskId);
        } finally {
            setPageEventsEnabled(false);
        }

        if (success) {
            XLog.i("Auto input succeed");
            if (SPUtils.copyToClipboardEnabled(this)
                    && SPUtils.shouldClearClipboard(this)) {
                ClipboardUtils.clearClipboard(this);
            }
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
        String lastFound = null;
        boolean firstRead = true;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            long elapsed = SystemClock.uptimeMillis() - start;
            if (learnFromTyping(finder, page)) {
                return true;
            }

            List<AccessibilityPageNode> inputs = finder.findRemembered(page, createMemory());
            if (inputs.isEmpty()) {
                // 短信刚到时光标所在的数字输入框多半就是要填的，之后才打开的页面则不一定
                inputs = finder.find(page, focusFirst, elapsed < PROMPT_DELAY);
            }
            if (!inputs.isEmpty()) {
                // 刚打开的页面可能还没载入完，连续两次找到相同的输入框才填
                String found = page.indexOf(inputs.get(0)) + "/" + CodeInputFinder.editableNodes(page).size();
                if (!firstRead && !found.equals(lastFound) && elapsed < PAGE_TIMEOUT) {
                    lastFound = found;
                    sleep(MIN_READ_INTERVAL);
                    continue;
                }
                String key = prompted && inputs.size() == 1 ? createMemory().getKey(page, inputs.get(0)) : null;
                if (fillCode(inputs, smsCode)) {
                    if (key != null) {
                        // 提示后由用户点选的输入框
                        remember(key);
                    }
                    return true;
                }
                if (++failedTimes >= MAX_FILL_TIMES) {
                    showToast(R.string.auto_input_failed_prompt);
                    return false;
                }
            }
            lastFound = null;
            firstRead = false;

            if (!prompted && inputs.isEmpty() && elapsed > PROMPT_DELAY && finder.isCandidatePage(page)) {
                prompted = true;
                showToast(R.string.auto_input_choose_prompt);
            }
            if (elapsed > PAGE_TIMEOUT) {
                XLog.i("No SMS code input box found");
                return waitForTyping(finder, taskId);
            }
            waitForPageChange(POLL_INTERVAL, elapsed);
        }
        return false;
    }

    private InputMemory createMemory() {
        return new InputMemory(SPUtils.getRememberedInputs(this), mPagePackage, mPageSite);
    }

    /**
     * 用户自己输入了验证码时，记住那个输入框
     *
     * @return 用户是否已经输入
     */
    private boolean learnFromTyping(CodeInputFinder finder, List<AccessibilityPageNode> page) {
        AccessibilityPageNode typed = finder.findTyped(page);
        if (typed == null) {
            return false;
        }
        InputMemory memory = createMemory();
        if (!memory.contains(page, typed) && !finder.find(page, false, false).contains(typed)) {
            remember(memory.getKey(page, typed));
        }
        return true;
    }

    private boolean waitForTyping(CodeInputFinder finder, int taskId) {
        long deadline = SystemClock.uptimeMillis() + LEARN_TIMEOUT;
        while (taskId == mLatestTaskId.get() && SystemClock.uptimeMillis() < deadline) {
            if (learnFromTyping(finder, readPage())) {
                return true;
            }
            waitForPageChange(LEARN_TIMEOUT, 0);
        }
        return false;
    }

    private void remember(String key) {
        SPUtils.rememberInput(this, key);
        XLog.i("SMS code input box remembered");
        showToast(R.string.auto_input_remembered_prompt);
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
            waitForPageChange(POLL_INTERVAL, now - start);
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
            List<AccessibilityPageNode> page = readPage();
            match = WebIdentifierMatcher.match(page, webIdentifier);
            if (match != null && match.option.isChecked()) {
                List<AccessibilityPageNode> inputs = finder.findRemembered(page, createMemory());
                if (inputs.isEmpty() || !match.nodesAfterOption.contains(inputs.get(0))) {
                    inputs = finder.findAfterOption(match.nodesAfterOption);
                }
                if (!inputs.isEmpty() && fillCode(inputs, smsCode)) {
                    return true;
                }
            }
            if (SystemClock.uptimeMillis() > deadline) {
                boolean selected = match != null && match.option.isChecked();
                XLog.i("Web identifier selected: {}, but SMS code is not filled", selected);
                showPrompt(selected ? R.string.web_identifier_input_failed_prompt
                        : R.string.web_identifier_select_failed_prompt);
                return selected && waitForTyping(finder, taskId);
            }
            waitForPageChange(POLL_INTERVAL, 0);
        }
        return false;
    }

    private List<AccessibilityPageNode> readPage() {
        synchronized (mPageLock) {
            // 读取期间的变化也要算，所以在读取之前清除
            mPageChanged = false;
        }
        List<AccessibilityPageNode> nodes = new ArrayList<>();
        mPageSite = "";
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && !isIgnoredPackage(root.getPackageName()) && collectPageNodes(root, nodes)) {
                mPagePackage = root.getPackageName().toString();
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
        AccessibilityPageNode node = new AccessibilityPageNode(nodeInfo);
        if (ADDRESS_BAR_IDS.contains(node.getViewId())) {
            // 地址栏不是页面内容，只用来区分网站
            mPageSite = getSite(nodeInfo.getText());
            return true;
        }
        nodes.add(node);
        for (int i = 0; i < nodeInfo.getChildCount(); i++) {
            AccessibilityNodeInfo child = nodeInfo.getChild(i);
            if (child != null && !collectPageNodes(child, nodes)) {
                return false;
            }
        }
        return true;
    }

    private static String getSite(CharSequence address) {
        return address == null ? "" : address.toString().trim()
                .replaceFirst("^[a-zA-Z]+://", "").replaceFirst("[/?#\\s].*$", "").toLowerCase(Locale.ROOT);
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
            Thread.currentThread().interrupt();
        }
    }
}
