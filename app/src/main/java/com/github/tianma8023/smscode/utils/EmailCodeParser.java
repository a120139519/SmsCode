package com.github.tianma8023.smscode.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 Email 通知中解析验证码。
 * 信件多半不是验证码，所以比短信严格：要有明确的关键字，而且验证码就在附近，否则不处理。
 */
public class EmailCodeParser {

    private static final Pattern KEYWORD = Pattern.compile(
            "(?:驗證|验证|認證|认证|校驗|校验|確認|确认|登入|登录|動態|动态|安全|一次性)(?:密碼|密码|代碼|代码|碼|码)"
                    + "|(?:verification|security|confirmation|authentication|access|log-?in|sign-?in|one[- ]?time|single[- ]use|2fa)"
                    + "[- ]?(?:pass)?(?:code|password|pin)"
                    + "|(?<![a-z])(?:otp|passcode)(?![a-z])"
                    // 例如 "Your Example code is 123456"
                    + "|(?<![a-z])your (?:[\\w.]+ ){0,3}code(?: is|:)",
            Pattern.CASE_INSENSITIVE);

    /** 优惠码等不是验证码 */
    private static final Pattern OTHER_KEYWORD = Pattern.compile(
            "優惠|优惠|折扣|邀請碼|邀请码|推薦碼|推荐码|promo|coupon|discount|voucher|referral", Pattern.CASE_INSENSITIVE);

    /** 依次是分段数字、纯数字、含数字的大写英文 */
    private static final Pattern CODE = Pattern.compile(SegmentedCode.REGEX
            + "|(?<![A-Za-z0-9])(?:[0-9]{4,8}|(?=[A-Z]*[0-9])[A-Z0-9]{5,8})(?![A-Za-z0-9])");

    /** 金额、日期、时间、编号、网址等的一部分 */
    private static final Pattern BEFORE_OTHER = Pattern.compile(
            "(?:[0-9][,.:/-]|[$＄¥€£#@/_=©]\\s*|(?:TWD|NTD?|USD|CNY|RMB)[$＄\\s]*"
                    + "|(?:訂單|订单|單號|单号|編號|编号|order|invoice|ticket|末[四4三3]?[碼码])\\D{0,6})$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AFTER_OTHER = Pattern.compile(
            "^(?:[,.:/-][0-9]|[@/_%]|\\s*(?:元|圓|圆|分[鐘钟]|秒|小時|小时|年|min|sec|hour))", Pattern.CASE_INSENSITIVE);

    private static final int MAX_DISTANCE = 80;

    /** 关键字后面直接写明验证码，例如 "验证码为:"、"code is"、"验证码【" */
    private static final Pattern DIRECT_CODE = Pattern.compile(
            "^([\"”」』)）\\]】]?\\s*(?:(?:是|為|为|(?:is|IS)(?![A-Za-z]))\\s*[:：]?|[:：]|(?=[【「『\\[])))?"
                    + "\\s*[\"“「『(（\\[【]?\\s*([A-Za-z0-9]{4,8})(?![A-Za-z0-9]|[@/_%.-][A-Za-z0-9])");

    /** 句子还没结束，或后面才是真正的验证码，例如 "GitHub 123456" */
    private static final Pattern AFTER_WORD = Pattern.compile("^\\s+(?:[a-z]|[0-9]{4,8}(?![0-9]))");
    private static final Pattern AFTER_END = Pattern.compile("^(?:\\s*$|\\s*\\n|[\"”」』)）\\]】。，；,;])");

    /** "Your code is INVALID" 这种句子里的词，不是验证码 */
    private static final Pattern WORD = Pattern.compile(
            "BELOW|ABOVE|HERE|READY|VALID|INVALID|EXPIRED|REQUIRED|ENCLOSED|ATTACHED|SECRET|PRIVATE|NEVER|ONLY|INSIDE"
                    + "|SHOWN|SENT|YOUR|PLEASE|CODE|NULL");

    private EmailCodeParser() {
    }

    /**
     * @return 没有验证码或无法确定时返回空字符串
     */
    public static String parse(String content) {
        if (OTHER_KEYWORD.matcher(content).find()) {
            return "";
        }
        String direct = findDirectCode(content);
        if (!direct.isEmpty()) {
            return direct;
        }
        String best = "";
        int bestScore = Integer.MAX_VALUE;
        Matcher code = CODE.matcher(content);
        while (code.find()) {
            if (BEFORE_OTHER.matcher(content.substring(0, code.start())).find()
                    || AFTER_OTHER.matcher(content.substring(code.end())).find()) {
                continue;
            }
            int score = distanceToKeyword(content, code.start(), code.end());
            if (score > MAX_DISTANCE) {
                continue;
            }
            if (code.group().matches("(?:19|20)[0-9]{2}")) {
                score += MAX_DISTANCE; // 像年份，有其他内容时不选
            }
            if (score < bestScore) {
                bestScore = score;
                best = code.group().replaceAll("[^A-Z0-9]", "");
            }
        }
        return best;
    }

    /**
     * 寻找全是英文字母，或含有小写字母的验证码。它们看起来与一般单词相似，
     * 所以只接受关键字后面直接写明的，而且不能像单词。
     */
    private static String findDirectCode(String content) {
        Matcher keyword = KEYWORD.matcher(content);
        while (keyword.find()) {
            Matcher direct = DIRECT_CODE.matcher(content.substring(keyword.end()));
            // 有的关键字本身已包含 "is" 或冒号
            if (direct.find() && (direct.group(1) != null || keyword.group().matches("(?s).*(?:is|:)"))) {
                String code = direct.group(2);
                String after = content.substring(keyword.end() + direct.end(2));
                if (isLetterCode(keyword.group(), code, after)) {
                    return code;
                }
            }
        }
        return "";
    }

    private static boolean isLetterCode(String keyword, String code, String after) {
        if (code.matches("[A-Z0-9]*[0-9][A-Z0-9]*") || code.matches("[0-9]+[a-z]+")
                || AFTER_WORD.matcher(after).find()) {
            return false; // 前者由一般规则处理，后者是 30mins 这种时间
        }
        if (code.matches(".*[0-9].*")) {
            return true;
        }
        boolean chinese = keyword.matches(".*[^\\x00-\\x7F].*");
        if (code.matches("[A-Z]+")) {
            return !WORD.matcher(code).matches() && (chinese || keyword.matches(".*[a-z].*"));
        }
        if (code.matches(".+[A-Z].*")) {
            return true;
        }
        // 只有小写字母或只有首字母大写，与单词没有区别，只接受中文信件里写在句尾的
        return chinese && AFTER_END.matcher(after).find();
    }

    private static int distanceToKeyword(String content, int start, int end) {
        int distance = Integer.MAX_VALUE;
        Matcher keyword = KEYWORD.matcher(content);
        while (keyword.find()) {
            if (keyword.end() <= start) {
                distance = Math.min(distance, start - keyword.end());
            } else if (keyword.start() >= end) {
                // 验证码通常在关键字后面
                distance = Math.min(distance, (keyword.start() - end) * 2);
            }
        }
        return distance;
    }
}
