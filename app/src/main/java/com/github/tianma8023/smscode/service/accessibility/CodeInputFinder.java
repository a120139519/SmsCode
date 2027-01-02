package com.github.tianma8023.smscode.service.accessibility;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 寻找页面上的验证码输入框。无法确定时返回空列表，宁可不填也不误填。
 */
class CodeInputFinder {

    /** 说明文字或 id 表示这是验证码输入框 */
    private static final Pattern CODE_FIELD = Pattern.compile(
            "(?:驗證|验证|認證|认证|校驗|校验|動態|动态|簡訊|短信|一次性)(?:密碼|密码|碼|码|代碼|代码)"
                    + "|otp|one[-_ ]?time|passcode|verif\\w*[-_ ]?(?:code|number)"
                    + "|(?:sms|auth|security|login)[-_ ]?code", Pattern.CASE_INSENSITIVE);

    private static final String CODE_WORD =
            "(?:驗證|验证|認證|认证|校驗|校验|確認|确认|動態|动态|安全)(?:密碼|密码|代碼|代码|碼|码)"
                    + "|[-_ ]?(?:verification|security|confirmation|auth(?:entication)?|login)?[-_ ]?(?:code|otp)";
    /** 页面同时有图形验证码等几个验证码栏位时，写明来源的那一个才是要填的 */
    private static final Pattern EMAIL_CODE_FIELD = Pattern.compile(
            "(?:信件|郵件|邮件|電郵|电邮|信箱|郵箱|邮箱|e-?mail)(?:的|地址)?\\s*(?:" + CODE_WORD + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern SMS_CODE_FIELD = Pattern.compile(
            "(?:簡訊|短信|手機|手机|sms|phone|mobile)(?:的|號碼|号码)?\\s*(?:" + CODE_WORD + ")", Pattern.CASE_INSENSITIVE);

    /** 明确不是短信验证码的输入框 */
    private static final Pattern OTHER_FIELD = Pattern.compile(
            "圖形|图形|圖片|图片|captcha|安全碼|安全码|背面|末三碼|金額|金额|amount|(?<![a-z])pin(?![a-z])|cv[vc]|卡號|卡号|有效期"
                    + "|登入密碼|登录密码|使用者密碼|用户密码|(?<!one[-_ ]time )(?<!onetime )password"
                    + "|推薦碼|推荐码|邀請碼|邀请码|優惠|优惠|折扣|郵遞|邮政|promo|coupon|invit|referral|zip|postal|country"
                    + "|搜尋|搜索|搜寻|search|網址|网址|url|訊息|消息|留言|message|comment", Pattern.CASE_INSENSITIVE);

    /** 页面内容表示正在进行验证 */
    private static final Pattern VERIFY_PAGE = Pattern.compile(
            "驗證|验证|認證|认证|校驗|校验|動態密碼|动态密码|一次性密|簡訊碼|短信码"
                    + "|(?<![a-z])otp(?![a-z])|one[- ]?time|passcode|verif(?:y|ication)|(?:sms|security) code",
            Pattern.CASE_INSENSITIVE);

    /** 页面要用户去收信 */
    private static final Pattern EMAIL_PAGE = Pattern.compile(
            "信箱|郵箱|邮箱|信件|郵件|邮件|電郵|电邮|e-?mail|inbox|メール|이메일|correo|courriel", Pattern.CASE_INSENSITIVE);

    private static final Pattern PHONE_FIELD = Pattern.compile(
            "手機|手机|電話|电话|門號|phone|mobile", Pattern.CASE_INSENSITIVE);

    private static final int MIN_SPLIT_COUNT = 4;

    private final Pattern mCodeKeywords;
    private final String mCode;
    private final Pattern mSourceField;

    /**
     * @param codeKeywords 用户设置的验证码关键字
     * @param fromEmail    验证码来自 Email，不是短信
     */
    CodeInputFinder(Pattern codeKeywords, String code, boolean fromEmail) {
        mCodeKeywords = codeKeywords;
        mCode = code;
        mSourceField = fromEmail ? EMAIL_CODE_FIELD : SMS_CODE_FIELD;
    }

    /**
     * @param focusFirst 是否优先使用光标所在的输入框
     * @param trustFocus 页面没有验证字样时，是否接受光标所在的数字输入框
     * @return 要填入的输入框。分格输入框会返回多个，每个填一位；找不到时为空列表
     */
    <T extends PageNode> List<T> find(List<T> nodes, boolean focusFirst, boolean trustFocus) {
        if (isCodeShown(nodes)) {
            return Collections.emptyList();
        }
        List<T> focused = findFocused(nodes, trustFocus);
        if (focusFirst && !focused.isEmpty()) {
            return focused;
        }
        List<T> identified = findIdentified(nodes);
        if (!identified.isEmpty()) {
            return identified;
        }
        if (!focused.isEmpty()) {
            return focused;
        }
        List<T> inputs = editableNodes(nodes);
        if (inputs.size() == 1 && isVerifyPage(nodes) && canFillUnlabelled(nodes, inputs.get(0))) {
            return inputs;
        }
        return Collections.emptyList();
    }

    /**
     * 寻找网页识别码选项之后的输入框。页面已核对过，所以唯一的输入框可以直接使用。
     */
    <T extends PageNode> List<T> findAfterOption(List<T> nodesAfterOption) {
        List<T> identified = findIdentified(nodesAfterOption);
        if (!identified.isEmpty()) {
            return identified;
        }
        List<T> inputs = editableNodes(nodesAfterOption);
        if (inputs.size() == 1 && !isOther(nodesAfterOption, inputs.get(0))) {
            return inputs;
        }
        return Collections.emptyList();
    }

    /** 页面上有没有可能要填的输入框，用来决定是否提醒用户 */
    <T extends PageNode> boolean isCandidatePage(List<T> nodes) {
        if (isCodeShown(nodes) || !isVerifyPage(nodes)) {
            return false;
        }
        for (T node : editableNodes(nodes)) {
            // 搜索、留言、手机号等输入框不会是要填的
            if (canFillUnlabelled(nodes, node)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 寻找用户以前指明过的输入框。
     *
     * @return 要填入的输入框，没有则为空列表
     */
    <T extends PageNode> List<T> findRemembered(List<T> nodes, InputMemory memory) {
        if (isCodeShown(nodes)) {
            return Collections.emptyList();
        }
        List<T> result = new ArrayList<>();
        for (T node : editableNodes(nodes)) {
            if (isReplaceable(node) && canRemember(nodes, node) && memory.contains(nodes, node)) {
                result.add(node);
            }
        }
        return result.size() == 1 ? result : Collections.<T>emptyList();
    }

    /**
     * 不确定信里的 mCode 是不是验证码时，只接受正在等 Email 验证码的页面，而且输入框写明是验证码、还空着。
     */
    <T extends PageNode> List<T> findWaiting(List<T> nodes) {
        if (isCodeShown(nodes) || !isVerifyPage(nodes)) {
            return Collections.emptyList();
        }
        boolean emailPage = false;
        for (T node : nodes) {
            emailPage |= EMAIL_PAGE.matcher(node.getLabel()).find();
        }
        List<T> inputs = emailPage ? findIdentified(nodes) : Collections.<T>emptyList();
        for (T node : inputs) {
            if (!node.getValue().isEmpty() || SMS_CODE_FIELD.matcher(node.getLabel()).find()
                    || SMS_CODE_FIELD.matcher(labelBefore(nodes, node)).find()) {
                return Collections.emptyList();
            }
        }
        return inputs;
    }

    /**
     * 各个验证码输入框里已有的内容，用来得知用户自己输入了什么
     */
    <T extends PageNode> List<String> findTypedCodes(List<T> nodes) {
        List<String> result = new ArrayList<>();
        for (T node : editableNodes(nodes)) {
            String value = node.getValue().replaceAll("[\\s-]", "");
            if (value.matches("[A-Za-z0-9]{4,10}") && isCodeInput(nodes, node)) {
                result.add(value);
            }
        }
        return result;
    }

    <T extends PageNode> boolean hasCodeInput(List<T> nodes) {
        for (T node : editableNodes(nodes)) {
            if (isCodeInput(nodes, node)) {
                return true;
            }
        }
        return false;
    }

    /** 文字或 id 写明是验证码输入框 */
    private <T extends PageNode> boolean isCodeInput(List<T> nodes, T node) {
        return !isOther(nodes, node)
                && (isCodeText(node.getLabel()) || isCodeText(labelBefore(nodes, node)) || isCodeId(node));
    }

    /**
     * 寻找用户自己输入了这个验证码的输入框，这表明它就是正确的栏位。
     *
     * @return 没有或不适合记住时返回 null
     */
    <T extends PageNode> T findTyped(List<T> nodes) {
        if (isCodeShown(nodes)) {
            return null;
        }
        T result = null;
        for (T node : editableNodes(nodes)) {
            if (isCode(node)) {
                if (result != null || !canRemember(nodes, node)) {
                    return null;
                }
                result = node;
            }
        }
        return result;
    }

    /**
     * 自动填入之后，用户又把验证码输入到另一个输入框，这表明刚才填错了。
     *
     * @param filledKey 刚才填入的输入框的特征
     * @return 正确的输入框，没有或无法确定时返回 null
     */
    <T extends PageNode> T findCorrection(List<T> nodes, InputMemory memory, String filledKey) {
        T result = null;
        for (T node : editableNodes(nodes)) {
            if (isCode(node) && !memory.getKey(nodes, node).equals(filledKey)) {
                if (result != null || !canRemember(nodes, node)) {
                    return null;
                }
                result = node;
            }
        }
        return result;
    }

    /**
     * 只使用光标所在的输入框，用户已指定在这个网站要自己点选。
     */
    <T extends PageNode> List<T> findFocusedOnly(List<T> nodes) {
        if (isCodeShown(nodes)) {
            return Collections.emptyList();
        }
        for (T node : editableNodes(nodes)) {
            if (node.isFocused()) {
                List<T> split = findSplitInputs(nodes);
                if (split.contains(node)) {
                    return split;
                }
                return isReplaceable(node) && canRemember(nodes, node)
                        ? Collections.singletonList(node) : Collections.<T>emptyList();
            }
        }
        return Collections.emptyList();
    }

    private boolean isCode(PageNode node) {
        return node.getValue().replaceAll("[\\s-]", "").equals(mCode);
    }

    /** 搜索、留言、信用卡安全码等栏位，以及分格输入框的其中一格，都不能记住 */
    private <T extends PageNode> boolean canRemember(List<T> nodes, T node) {
        return !isOther(nodes, node) && !isTooShort(node) && !isInSplitRun(nodes, node);
    }

    /** 页面显示着这个验证码，是短信或聊天界面，不是要填的页面 */
    private <T extends PageNode> boolean isCodeShown(List<T> nodes) {
        for (T node : nodes) {
            if (!node.isEditable() && node.getLabel().contains(mCode)) {
                return true;
            }
        }
        return false;
    }

    private boolean isReplaceable(PageNode node) {
        String value = node.getValue();
        return value.isEmpty() || value.length() == mCode.length() && value.matches("[0-9]+");
    }

    private <T extends PageNode> List<T> findIdentified(List<T> nodes) {
        // 0. 写明是信件或短信验证码的输入框
        List<T> matched = new ArrayList<>();
        for (T node : editableNodes(nodes)) {
            if ((mSourceField.matcher(node.getLabel()).find()
                    || !isOtherText(node.getLabel()) && mSourceField.matcher(labelBefore(nodes, node)).find())
                    && !node.getValue().contains("@") && !isTooShort(node) && !isInSplitRun(nodes, node)) {
                matched.add(node);
            }
        }
        if (matched.size() == 1) {
            return matched;
        }
        matched.clear();
        // 1. 输入框自己的提示文字
        for (T node : editableNodes(nodes)) {
            if (isCodeText(node.getLabel()) && !isTooShort(node)) {
                matched.add(node);
            }
        }
        if (matched.size() == 1) {
            return matched;
        }
        // 2. 一格一位数的输入框
        List<T> split = findSplitInputs(nodes);
        if (!split.isEmpty()) {
            return split;
        }
        if (!matched.isEmpty()) {
            return Collections.emptyList();
        }
        // 3. 输入框前面的文字
        for (T node : editableNodes(nodes)) {
            if (!isOtherText(node.getLabel()) && isCodeText(labelBefore(nodes, node))
                    && !isTooShort(node) && !isInSplitRun(nodes, node)) {
                matched.add(node);
            }
        }
        if (matched.size() == 1) {
            return matched;
        }
        List<T> inputs = editableNodes(nodes);
        // 4. 输入框的 id。用户看不到，可能与用途不符，所以文字都不能确定时才使用
        if (matched.isEmpty()) {
            for (T node : inputs) {
                if (isCodeId(node) && canFillUnlabelled(nodes, node)
                        && !isTooShort(node) && !isInSplitRun(nodes, node)) {
                    matched.add(node);
                }
            }
            if (matched.size() == 1) {
                return matched;
            }
        }
        // 5. 前一个是手机号，后一个是验证码
        if (matched.isEmpty() && inputs.size() == 2 && isVerifyPage(nodes)
                && isPhone(nodes, inputs.get(0)) && !isPhone(nodes, inputs.get(1))
                && canFillUnlabelled(nodes, inputs.get(1))) {
            return inputs.subList(1, 2);
        }
        return Collections.emptyList();
    }

    /**
     * 连续且中间没有文字的输入框，数量与验证码位数相同，才视为分格输入框
     */
    private <T extends PageNode> List<T> findSplitInputs(List<T> nodes) {
        List<T> result = Collections.emptyList();
        List<T> run = new ArrayList<>();
        for (int i = 0; i <= nodes.size(); i++) {
            T node = i < nodes.size() ? nodes.get(i) : null;
            if (node != null && node.isEditable()) {
                run.add(node);
            } else if (node == null || !node.getLabel().isEmpty()) {
                if (isSplitRun(run)) {
                    if (!result.isEmpty()) {
                        return Collections.emptyList();
                    }
                    result = run;
                }
                run = new ArrayList<>();
            }
        }
        return result;
    }

    /** 是否属于位数与验证码不符的分格输入框，不能把整个验证码填进其中一格 */
    private static <T extends PageNode> boolean isInSplitRun(List<T> nodes, T target) {
        int count = 0;
        boolean found = false;
        for (T node : nodes) {
            if (node.isEditable()) {
                count++;
                found |= node == target;
            } else if (!node.getLabel().isEmpty()) {
                if (found) {
                    break;
                }
                count = 0;
            }
        }
        return found && count >= MIN_SPLIT_COUNT;
    }

    private boolean isTooShort(PageNode node) {
        return node.getMaxLength() > 0 && node.getMaxLength() < mCode.length();
    }

    private <T extends PageNode> boolean isSplitRun(List<T> run) {
        if (run.size() != mCode.length() || run.size() < MIN_SPLIT_COUNT) {
            return false;
        }
        for (T node : run) {
            if (node.getMaxLength() > 1 || node.getValue().length() > 1 || isOtherText(node.getLabel())) {
                return false;
            }
        }
        return true;
    }

    private <T extends PageNode> List<T> findFocused(List<T> nodes, boolean trustFocus) {
        for (T node : editableNodes(nodes)) {
            if (node.isFocused() && canFillUnlabelled(nodes, node)
                    && (trustFocus && node.isNumeric() || isVerifyPage(nodes))) {
                // 光标在分格输入框的其中一格时，要填全部
                List<T> split = findSplitInputs(nodes);
                if (split.contains(node)) {
                    return split;
                }
                return isTooShort(node) || isInSplitRun(nodes, node)
                        ? Collections.<T>emptyList() : Collections.singletonList(node);
            }
        }
        return Collections.emptyList();
    }

    /**
     * 没有文字表明用途的输入框，已有其他内容时不覆盖
     */
    private <T extends PageNode> boolean canFillUnlabelled(List<T> nodes, T node) {
        return isReplaceable(node) && !isOther(nodes, node) && !isPhone(nodes, node);
    }

    private <T extends PageNode> boolean isOther(List<T> nodes, T node) {
        return isOtherText(getDescription(nodes, node));
    }

    private <T extends PageNode> boolean isPhone(List<T> nodes, T node) {
        return node.getValue().replaceAll("[-+ ]", "").matches("[0-9]{8,}") && mCode.length() < 8
                || PHONE_FIELD.matcher(getDescription(nodes, node)).find() && !isCodeText(getDescription(nodes, node))
                || PHONE_FIELD.matcher(labelBefore(nodes, node)).find() && !isCodeText(labelBefore(nodes, node));
    }

    static <T extends PageNode> List<T> editableNodes(List<T> nodes) {
        List<T> result = new ArrayList<>();
        for (T node : nodes) {
            if (node.isEditable()) {
                result.add(node);
            }
        }
        return result;
    }

    /** 说明输入框用途的文字，依次是它自己的、它前面的，都没有时才用 id */
    private static <T extends PageNode> String getDescription(List<T> nodes, T node) {
        if (!node.getLabel().isEmpty()) {
            return node.getLabel();
        }
        String label = labelBefore(nodes, node);
        return !label.isEmpty() ? label : isCodeId(node) ? "" : node.getViewId();
    }

    private static boolean isCodeId(PageNode node) {
        return CODE_FIELD.matcher(node.getViewId()).find();
    }

    /** 输入框与前一个输入框之间最靠近的文字。按钮不算，例如"获取验证码" */
    static <T extends PageNode> String labelBefore(List<T> nodes, T target) {
        String label = "";
        for (T node : nodes) {
            if (node == target) {
                return label;
            }
            if (node.isEditable()) {
                label = "";
            } else if (!node.isButton() && node.getLabel().matches("(?s).*[\\p{L}].*")) {
                label = node.getLabel();
            }
        }
        return "";
    }

    private static <T extends PageNode> boolean isVerifyPage(List<T> nodes) {
        for (T node : nodes) {
            if (VERIFY_PAGE.matcher(node.getLabel()).find()) {
                return true;
            }
        }
        return false;
    }

    private boolean isCodeText(String text) {
        return !isOtherText(text)
                && (CODE_FIELD.matcher(text).find() || mCodeKeywords.matcher(text).find());
    }

    private static boolean isOtherText(String text) {
        return OTHER_FIELD.matcher(text).find();
    }
}
