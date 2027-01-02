package com.github.tianma8023.smscode.service.accessibility;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Telephony;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.constant.NotificationConst;
import com.github.tianma8023.smscode.constant.PrefConst;
import com.github.tianma8023.smscode.entity.EmailPattern;
import com.github.tianma8023.smscode.entity.FillRecord;
import com.github.tianma8023.smscode.entity.FillRecord.Result;
import com.github.tianma8023.smscode.entity.SiteProfile;
import com.github.tianma8023.smscode.utils.ClipboardUtils;
import com.github.tianma8023.smscode.utils.EmailCodeParser;
import com.github.tianma8023.smscode.utils.FillHistory;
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
import java.util.regex.Pattern;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * An accessibility service that can input SMS code automatically.
 */
public class SmsCodeAutoInputService extends BaseAccessibilityService {

    /** 短信到达后，等待用户打开验证页面的时间 */
    private static final int PAGE_TIMEOUT = 30000;
    /** 银行短信常比验证视窗先到。识别码必须完全相同才会填，因此可以等久一点 */
    private static final int WEB_IDENTIFIER_PAGE_TIMEOUT = 60000;
    /** 页面有变化时会立即重新读取，这里是没收到变化通知时的间隔 */
    private static final int POLL_INTERVAL = 1000;
    /** 两次读取之间至少相隔的时间，避免动画等连续变化时读得太频繁 */
    private static final int MIN_READ_INTERVAL = 100;
    /** 用户常会先打开信件看一眼，再回到要填的页面 */
    private static final int EMAIL_PAGE_TIMEOUT = 60000;
    /** 等待较久后降低读取页面的频率 */
    private static final int SLOW_READ_DELAY = 6000;
    private static final int SLOW_READ_INTERVAL = 300;
    private static final int MAX_INCOMPLETE_READS = 3;
    /** 没有自动填入时，等待用户自己输入验证码的时间，用来记住正确的输入框 */
    private static final int LEARN_TIMEOUT = 120000;
    /** 多半没有验证码的信，只看一下页面是否正在等验证码 */
    private static final int UNLIKELY_EMAIL_TIMEOUT = 15000;
    /** 自动填入后，留意用户是否改填到其他输入框的时间 */
    private static final int CORRECTION_TIMEOUT = 30000;

    /**
     * 平时也要声明的事件。这种事件很少出现，不会增加耗电，但 Chrome 依此判断无障碍服务的需求：
     * 没有声明时，Chrome 只提供精简的网页内容，单选按钮没有选取状态，点选也不起作用。
     */
    private static final int IDLE_EVENTS = AccessibilityEvent.TYPE_ANNOUNCEMENT;

    /** 等待验证码页面时才需要的事件 */
    private static final int PAGE_EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            | AccessibilityEvent.TYPE_WINDOWS_CHANGED
            | AccessibilityEvent.TYPE_VIEW_FOCUSED
            | AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;

    /** 各浏览器地址栏的 id */
    private static final Set<String> ADDRESS_BAR_IDS = new HashSet<>(Arrays.asList(
            "url_bar", "location_bar_edit_text", "mozac_browser_toolbar_url_view", "url_field", "omnibarTextInput"));
    private static final Pattern SITE = Pattern.compile("[\\p{L}\\p{N}_.-]+\\.[\\p{L}\\p{N}-]+(?::[0-9]+)?");
    private static final int PROMPT_DELAY = 3000;

    private static final int MAX_FILL_TIMES = 2;
    private static final int FILL_TIMEOUT = 2000;
    private static final int FILL_POLL_INTERVAL = 100;

    private static final int WEB_IDENTIFIER_SELECT_TIMEOUT = 10000;
    /** 点选后这么久仍未选中，就再点一次。单选按钮重复点选不会取消 */
    private static final int WEB_IDENTIFIER_CLICK_INTERVAL = 2000;

    /** 每收到一条新验证码就加一，使仍在等待页面的旧任务停止 */
    private final AtomicInteger mLatestTaskId = new AtomicInteger();
    /** 还没结束的验证码任务。不含 watchEmail，它不能打断这些任务 */
    private final AtomicInteger mCodeTasks = new AtomicInteger();
    /** 验证码任务已不再尝试填入，只是留意用户自己输入 */
    private volatile boolean mOnlyLearning;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    private Handler mInnerHandler;

    private final Object mPageLock = new Object();
    private boolean mPageChanged;

    /** 最近一次读取的页面所属的应用和网站 */
    private String mPagePackage = "";
    private String mPageSite = "";

    /** 最近连续几次读取时，都有元素刚好消失 */
    private int mIncompleteReads;

    /** 以下只属于正在进行的任务 */
    private boolean mFromEmail;
    /** 最近一次读到的网址，以及它属于哪个浏览器 */
    private String mLastSite = "";
    private String mLastSitePackage = "";
    private SiteProfile mProfile;
    /** 刚才自动填入的输入框的特征，分格输入框则为 null */
    private String mFilledInput;

    private static volatile SmsCodeAutoInputService sInstance;

    /**
     * 开始自动输入，无障碍服务没有开启时不做任何事
     *
     * @param webIdentifier 短信中的网页识别码，短信没有提到时为 null
     */
    public static void start(Context context, String smsCode, String webIdentifier, boolean fromEmail) {
        SmsCodeAutoInputService service = sInstance;
        if (service == null) {
            XLog.i("Accessibility service is not running");
            FillHistory.addRecord(context, new FillRecord(
                    System.currentTimeMillis(), Result.SERVICE_OFF, "", "", fromEmail));
            return;
        }
        int taskId = service.mLatestTaskId.incrementAndGet();
        service.wakeUp();
        try {
            service.mOnlyLearning = false;
            service.mCodeTasks.incrementAndGet();
            service.mExecutor.execute(() -> {
                try {
                    service.autoInputSmsCode(smsCode, webIdentifier, fromEmail, taskId);
                } finally {
                    service.mCodeTasks.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            XLog.i("Accessibility service is stopping");
        }
    }

    /**
     * 信里可能有验证码，但没有把握。只在页面正好等着填验证码时才填，
     * 用户自己输入时则记住这个寄件人的写法。
     *
     * @param content 已统一字符格式的信件内容，只留在内存里
     */
    public static void watchEmail(Context context, String sender, String content, EmailCodeParser.Result result) {
        SmsCodeAutoInputService service = sInstance;
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (power != null && !power.isInteractive()) {
            return; // 没有在看手机
        }
        if (service == null || !SPUtils.autoInputCodeEnabled(context) || service.mCodeTasks.get() > 0 && !service.mOnlyLearning) {
            return;
        }
        int taskId = service.mLatestTaskId.incrementAndGet();
        service.wakeUp();
        try {
            service.mExecutor.execute(() -> service.watchEmail(sender, content, result.code,
                    result.related && result.codeSeen ? LEARN_TIMEOUT : UNLIKELY_EMAIL_TIMEOUT, taskId));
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
     * 平时几乎不接收事件，等待验证码页面时才接收，以节省电量
     */
    private void setPageEventsEnabled(boolean enabled) {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            return;
        }
        info.eventTypes = enabled ? IDLE_EVENTS | PAGE_EVENTS : IDLE_EVENTS;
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

    private void startTask(boolean fromEmail) {
        mFromEmail = fromEmail;
        mLastSite = "";
        mLastSitePackage = "";
        mProfile = null;
        mFilledInput = null;
    }

    private void autoInputSmsCode(String smsCode, String webIdentifier, boolean fromEmail, int taskId) {
        if (taskId != mLatestTaskId.get()) {
            return;
        }
        startTask(fromEmail);
        CodeInputFinder finder = new CodeInputFinder(SmsCodeUtils.getCodeKeywordsPattern(this), smsCode, fromEmail);
        setPageEventsEnabled(true);
        try {
            boolean success = webIdentifier == null
                    ? tryToAutoInputSMSCode(finder, smsCode, taskId)
                    : tryToAutoInputWithWebIdentifier(finder, smsCode, webIdentifier, taskId);
            if (success) {
                XLog.i("Auto input succeed");
                if (SPUtils.copyToClipboardEnabled(this)
                        && SPUtils.shouldClearClipboard(this)) {
                    ClipboardUtils.clearClipboard(this);
                }
                if (mFilledInput != null) {
                    watchForCorrection(finder, mFilledInput, taskId);
                }
            }
        } finally {
            setPageEventsEnabled(false);
        }
    }

    private void watchEmail(String sender, String content, String candidate, int timeout, int taskId) {
        startTask(true);
        CodeInputFinder finder = new CodeInputFinder(SmsCodeUtils.getCodeKeywordsPattern(this), candidate, true);
        setPageEventsEnabled(true);
        boolean filled = false;
        boolean pageSeen = false;
        String packageName = "";
        String site = "";
        try {
            long deadline = SystemClock.uptimeMillis() + timeout;
            long remaining;
            while (taskId == mLatestTaskId.get() && (remaining = deadline - SystemClock.uptimeMillis()) > 0) {
                List<AccessibilityPageNode> page = readPage();
                if (finder.hasCodeInput(page)) {
                    if (!pageSeen) {
                        // 留时间让用户打开信件，再回来输入
                        deadline = SystemClock.uptimeMillis() + LEARN_TIMEOUT;
                    }
                    pageSeen = true;
                    packageName = mPagePackage;
                    site = mPageSite;
                }
                for (String typed : finder.findTypedCodes(page)) {
                    EmailPattern pattern = typed.equals(candidate) && filled ? null
                            : EmailPattern.learn(sender, content, typed);
                    if (pattern != null) {
                        FillHistory.addEmailPattern(this, pattern);
                        addRecord(filled ? Result.CORRECTED : Result.TYPED);
                        XLog.i("Email pattern remembered");
                        showToast(R.string.auto_input_email_learned_prompt);
                        return;
                    }
                }
                if (!filled && !candidate.isEmpty() && getProfile().action == SiteProfile.Action.AUTO) {
                    List<AccessibilityPageNode> inputs = withoutAvoided(page, finder.findWaiting(page));
                    if (!inputs.isEmpty() && fillCode(inputs, candidate)) {
                        filled = true;
                        addRecord(Result.FILLED);
                        XLog.i("Auto input succeed");
                    }
                }
                waitForPageChange((int) remaining, SLOW_READ_DELAY + 1);
            }
            // 没有打开验证页面时，多半只是无关的信
            if (pageSeen && !filled && taskId == mLatestTaskId.get()) {
                addRecord(Result.EMAIL_UNRECOGNIZED, packageName, site);
            }
        } finally {
            setPageEventsEnabled(false);
        }
    }

    /**
     * 自动填入后，用户又把验证码输入到另一个输入框时，改为记住那一个，以后不再填错
     */
    private void watchForCorrection(CodeInputFinder finder, String filledInput, int taskId) {
        String packageName = mPagePackage;
        String site = mPageSite;
        mOnlyLearning = taskId == mLatestTaskId.get();
        long start = SystemClock.uptimeMillis();
        boolean firstRead = true;
        long elapsed;
        while (taskId == mLatestTaskId.get()
                && (elapsed = SystemClock.uptimeMillis() - start) < CORRECTION_TIMEOUT) {
            List<AccessibilityPageNode> page = readPage();
            if (!page.isEmpty()) {
                if (!packageName.equals(mPagePackage) || !site.equals(mPageSite)
                        || CodeInputFinder.editableNodes(page).isEmpty()) {
                    return;
                }
                InputMemory memory = createMemory();
                AccessibilityPageNode correct = finder.findCorrection(page, memory, filledInput);
                if (correct != null) {
                    if (firstRead) {
                        // 刚填完就有相同内容，是页面自己同步的，不是用户输入的
                        return;
                    }
                    SiteProfile profile = loadProfile();
                    profile.avoid(filledInput);
                    profile.learn(memory.getKey(page, correct));
                    FillHistory.saveSite(this, profile);
                    addRecord(Result.CORRECTED);
                    XLog.i("SMS code input box corrected");
                    showToast(R.string.auto_input_corrected_prompt);
                    return;
                }
                firstRead = false;
            }
            waitForPageChange(POLL_INTERVAL, elapsed);
        }
    }

    /** 重新读取当前网站的设置，用户可能刚在界面上更改过 */
    private SiteProfile loadProfile() {
        mProfile = FillHistory.getSite(this, mPagePackage, mPageSite);
        return mProfile;
    }

    /** 当前网站的设置，读取页面时会频繁用到 */
    private SiteProfile getProfile() {
        return mProfile != null && mProfile.matches(mPagePackage, mPageSite) ? mProfile : loadProfile();
    }

    /** 记录在当前页面上的结果 */
    private void addRecord(Result result) {
        SiteProfile profile = loadProfile();
        profile.lastTime = System.currentTimeMillis();
        FillHistory.saveSite(this, profile);
        addRecord(result, mPagePackage, mPageSite);
    }

    private void addRecord(Result result, String packageName, String site) {
        FillHistory.addRecord(this,
                new FillRecord(System.currentTimeMillis(), result, packageName, site, mFromEmail));
    }

    /** 用户指定在这个网站只复制 */
    private void copyOnly(String smsCode) {
        if (!SPUtils.copyToClipboardEnabled(this)) {
            ClipboardUtils.copyToClipboard(this, smsCode);
        }
        addRecord(Result.COPIED);
        showToast(R.string.auto_input_copied_prompt);
    }

    /**
     * 寻找验证码输入框并填入。页面可能还没打开或还在载入，所以会等待一段时间。
     *
     * @return 确认已填入则返回true，否则返回false
     */
    private boolean tryToAutoInputSMSCode(CodeInputFinder finder, String smsCode, int taskId) {
        boolean focusFirst = PrefConst.FOCUS_MODE_MANUAL.equals(SPUtils.getFocusMode(this));
        long start = SystemClock.uptimeMillis();
        boolean prompted = false;
        int failedTimes = 0;
        String lastFound = null;
        int timeout = mFromEmail ? EMAIL_PAGE_TIMEOUT : PAGE_TIMEOUT;
        boolean firstRead = true;
        boolean candidateFound = false;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            long elapsed = SystemClock.uptimeMillis() - start;
            if (learnFromTyping(finder, page)) {
                return true;
            }

            SiteProfile.Action action = getProfile().action;
            List<AccessibilityPageNode> inputs;
            if (action == SiteProfile.Action.FOCUSED) {
                inputs = finder.findFocusedOnly(page);
            } else {
                inputs = finder.findRemembered(page, createMemory());
                if (inputs.isEmpty()) {
                    // 短信刚到时光标所在的数字输入框多半就是要填的，之后才打开的页面则不一定
                    inputs = withoutAvoided(page, finder.find(page, focusFirst, elapsed < PROMPT_DELAY));
                }
            }
            candidateFound = finder.isCandidatePage(page);
            if (action == SiteProfile.Action.COPY && (candidateFound || !inputs.isEmpty())) {
                copyOnly(smsCode);
                return false;
            }
            if (!inputs.isEmpty()) {
                // 刚打开的页面可能还没载入完，连续两次找到相同的输入框才填
                String found = page.indexOf(inputs.get(0)) + "/" + CodeInputFinder.editableNodes(page).size();
                if (!firstRead && !found.equals(lastFound) && elapsed < timeout) {
                    lastFound = found;
                    sleep(MIN_READ_INTERVAL);
                    continue;
                }
                String key = inputs.size() == 1 ? createMemory().getKey(page, inputs.get(0)) : null;
                if (fillCode(inputs, smsCode)) {
                    if (prompted && key != null && action == SiteProfile.Action.AUTO) {
                        // 提示后由用户点选的输入框
                        remember(key);
                    }
                    mFilledInput = key;
                    addRecord(Result.FILLED);
                    return true;
                }
                if (++failedTimes >= MAX_FILL_TIMES) {
                    showToast(R.string.auto_input_failed_prompt);
                    addRecord(Result.REJECTED);
                    return waitForTyping(finder, taskId);
                }
            }
            lastFound = null;
            firstRead = false;

            if (!prompted && inputs.isEmpty() && elapsed > PROMPT_DELAY && candidateFound) {
                prompted = true;
                showToast(R.string.auto_input_choose_prompt);
            }
            if (elapsed > timeout) {
                XLog.i("No SMS code input box found");
                if (candidateFound) {
                    addRecord(Result.NO_INPUT);
                } else {
                    // 用户在看的是无关的页面，不记录是哪里
                    addRecord(Result.NO_PAGE, "", "");
                }
                return waitForTyping(finder, taskId);
            }
            waitForPageChange(POLL_INTERVAL, elapsed);
        }
        return false;
    }

    private InputMemory createMemory() {
        SiteProfile profile = getProfile();
        return new InputMemory(profile.getLearned(), profile.getAvoided(), mPagePackage, mPageSite);
    }

    /** 去掉以前填错过的输入框 */
    private List<AccessibilityPageNode> withoutAvoided(List<AccessibilityPageNode> page,
                                                       List<AccessibilityPageNode> inputs) {
        return inputs.size() == 1 && createMemory().isAvoided(page, inputs.get(0))
                ? new ArrayList<>() : inputs;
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
        if (!memory.contains(page, typed) && (memory.isAvoided(page, typed)
                || !finder.find(page, false, false).contains(typed))) {
            remember(memory.getKey(page, typed));
        }
        addRecord(Result.TYPED);
        return true;
    }

    private boolean waitForTyping(CodeInputFinder finder, int taskId) {
        long deadline = SystemClock.uptimeMillis() + LEARN_TIMEOUT;
        mOnlyLearning = taskId == mLatestTaskId.get();
        while (taskId == mLatestTaskId.get() && SystemClock.uptimeMillis() < deadline) {
            if (learnFromTyping(finder, readPage())) {
                return true;
            }
            waitForPageChange(LEARN_TIMEOUT, 0);
        }
        return false;
    }

    private void remember(String key) {
        SiteProfile profile = loadProfile();
        profile.learn(key);
        FillHistory.saveSite(this, profile);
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
    private boolean tryToAutoInputWithWebIdentifier(CodeInputFinder finder, String smsCode,
                                                   String webIdentifier, int taskId) {
        boolean unknown = WebIdentifierParser.UNKNOWN.equals(webIdentifier);
        WebIdentifierMatcher.Match<AccessibilityPageNode> match = null;
        long start = SystemClock.uptimeMillis();
        boolean optionsShown = false;
        boolean pageSeen = false;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            match = unknown ? null : WebIdentifierMatcher.match(page, webIdentifier);
            if (match != null) {
                break;
            }
            long now = SystemClock.uptimeMillis();
            optionsShown = WebIdentifierMatcher.hasOptions(page);
            pageSeen |= optionsShown || finder.isCandidatePage(page);
            if (unknown && pageSeen) {
                showPrompt(R.string.web_identifier_unknown_prompt);
                addRecord(Result.IDENTIFIER_UNKNOWN);
                return false;
            }
            // 已有不相符的选项时也要继续等，那可能是商店页面的付款方式，银行的视窗还没出现
            if (now - start > WEB_IDENTIFIER_PAGE_TIMEOUT) {
                break;
            }
            waitForPageChange(POLL_INTERVAL, now - start);
        }
        if (taskId != mLatestTaskId.get()) {
            return false;
        }
        if (match == null) {
            if (!pageSeen) {
                // 手机上一直没有出现验证页面，多半是在电脑等其他设备上使用，不打扰用户
                XLog.i("No verification page found");
                addRecord(Result.NO_PAGE, "", "");
                return false;
            }
            XLog.i("No option is identical to the web identifier");
            if (optionsShown) {
                addRecord(Result.IDENTIFIER_NOT_FOUND);
            } else {
                // 页面已经离开，现在看的可能是无关的页面
                addRecord(Result.IDENTIFIER_NOT_FOUND, "", "");
            }
            return false;
        }

        SiteProfile.Action action = getProfile().action;
        if (action == SiteProfile.Action.COPY) {
            copyOnly(smsCode);
            return false;
        }

        if (!match.option.isChecked()) {
            match.option.getNodeInfo().performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        long clickTime = SystemClock.uptimeMillis();

        // 重新读取页面，确认识别码仍然相同并且已选中
        long deadline = SystemClock.uptimeMillis() + WEB_IDENTIFIER_SELECT_TIMEOUT;
        boolean prompted = false;
        while (taskId == mLatestTaskId.get()) {
            List<AccessibilityPageNode> page = readPage();
            match = WebIdentifierMatcher.match(page, webIdentifier);
            if (match != null && match.option.isChecked()) {
                List<AccessibilityPageNode> inputs;
                if (action == SiteProfile.Action.FOCUSED) {
                    inputs = finder.findFocusedOnly(match.nodesAfterOption);
                    if (inputs.isEmpty() && !prompted) {
                        prompted = true;
                        deadline = SystemClock.uptimeMillis() + PAGE_TIMEOUT;
                        showToast(R.string.auto_input_choose_prompt);
                    }
                } else {
                    inputs = finder.findRemembered(page, createMemory());
                    if (inputs.isEmpty() || !match.nodesAfterOption.contains(inputs.get(0))) {
                        inputs = withoutAvoided(page, finder.findAfterOption(match.nodesNearOption));
                        if (inputs.isEmpty()) {
                            inputs = withoutAvoided(page, finder.findAfterOption(match.nodesAfterOption));
                        }
                    }
                }
                String key = inputs.size() == 1 ? createMemory().getKey(page, inputs.get(0)) : null;
                if (!inputs.isEmpty() && fillCode(inputs, smsCode)) {
                    mFilledInput = key;
                    addRecord(Result.FILLED);
                    return true;
                }
            }
            if (match != null && !match.option.isChecked()
                    && SystemClock.uptimeMillis() - clickTime > WEB_IDENTIFIER_CLICK_INTERVAL) {
                match.option.getNodeInfo().performAction(AccessibilityNodeInfo.ACTION_CLICK);
                clickTime = SystemClock.uptimeMillis();
            }
            if (SystemClock.uptimeMillis() > deadline) {
                boolean selected = match != null && match.option.isChecked();
                XLog.i("Web identifier selected: {}, but SMS code is not filled", selected);
                showPrompt(selected ? R.string.web_identifier_input_failed_prompt
                        : R.string.web_identifier_select_failed_prompt);
                addRecord(selected ? Result.NO_INPUT : Result.IDENTIFIER_NOT_SELECTED);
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
            if (root != null && !isIgnoredPackage(root.getPackageName()) && root.refresh()) {
                if (collectPageNodes(root, nodes, 0)) {
                    mIncompleteReads = 0;
                } else if (++mIncompleteReads < MAX_INCOMPLETE_READS) {
                    return new ArrayList<>();
                }
                // 有广告或倒数的页面一直在变，多次都读不完整时，就用读到的部分
                mPagePackage = root.getPackageName().toString();
                if (!mPageSite.isEmpty()) {
                    mLastSite = mPageSite;
                    mLastSitePackage = mPagePackage;
                } else if (mPagePackage.equals(mLastSitePackage)) {
                    // 页面往下滑时地址栏会收起来，换页时则会再出现
                    mPageSite = mLastSite;
                }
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
     * @param nodeInfo 已刷新的节点
     * @return 读取期间有元素消失则返回false
     */
    private boolean collectPageNodes(AccessibilityNodeInfo nodeInfo, List<AccessibilityPageNode> nodes, int depth) {
        AccessibilityPageNode node = new AccessibilityPageNode(nodeInfo, depth);
        if (ADDRESS_BAR_IDS.contains(node.getViewId())) {
            // 地址栏不是页面内容，只用来区分网站
            mPageSite = getSite(nodeInfo.getText());
            return true;
        }
        nodes.add(node);
        boolean complete = true;
        for (int i = 0; i < nodeInfo.getChildCount(); i++) {
            AccessibilityNodeInfo child = nodeInfo.getChild(i);
            if (child != null) {
                complete &= child.refresh() && collectPageNodes(child, nodes, depth + 1);
            }
        }
        return complete;
    }

    private static String getSite(CharSequence address) {
        String site = address == null ? "" : address.toString().trim()
                .replaceFirst("^[a-zA-Z]+://", "").replaceFirst("[/?#\\s].*$", "").toLowerCase(Locale.ROOT);
        // 用户正在地址栏输入的搜索文字不是网站
        return SITE.matcher(site).matches() ? site : "";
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
