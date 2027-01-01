package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.entity.SmsCodeRule;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 使用自定义规则解析短信。规则中除了选填的正则表达式，都是普通文字。
 */
public class SmsRuleParser {

    /** 关键字和内容之间允许出现的符号 */
    static final String SEPARATOR = "[\\s:：=＝為为是\\[【「『(（\"“']{0,6}";

    private static final String CODE = "(?<![A-Za-z0-9])[A-Za-z0-9]{4,10}(?![A-Za-z0-9])";

    private SmsRuleParser() {
    }

    /**
     * 规则是否适用于该短信
     */
    public static boolean matches(SmsCodeRule rule, String content) {
        return contains(content, rule.getCompany()) && contains(content, rule.getCodeKeyword());
    }

    /**
     * @return 第一条能取出验证码的规则的结果，没有则返回空字符串
     */
    static String parseSmsCode(List<SmsCodeRule> rules, String content) {
        for (SmsCodeRule rule : rules) {
            if (matches(rule, content)) {
                String code = isEmpty(rule.getCodeRegex())
                        ? findCodeByKeyword(rule.getCodeKeyword(), removeIdentifier(rule, content))
                        : findCodeByRegex(rule.getCodeRegex(), content);
                if (!code.isEmpty()) {
                    return code;
                }
            }
        }
        return "";
    }

    /**
     * 规则指定了识别码时，取不到也要返回 UNKNOWN，避免跳过网页核对。
     *
     * @return 含义同 {@link WebIdentifierParser#parse(String)}
     */
    public static String parseWebIdentifier(List<SmsCodeRule> rules, String content) {
        SmsCodeRule rule = findIdentifierRule(rules, content);
        if (rule == null) {
            return WebIdentifierParser.parse(content);
        }
        String identifier = WebIdentifierParser.forKeyword(rule.getIdentifierKeyword()).find(content);
        return identifier == null ? WebIdentifierParser.UNKNOWN : identifier;
    }

    static String stripWebIdentifier(List<SmsCodeRule> rules, String content) {
        SmsCodeRule rule = findIdentifierRule(rules, content);
        return WebIdentifierParser.strip(rule == null ? content : removeIdentifier(rule, content));
    }

    private static SmsCodeRule findIdentifierRule(List<SmsCodeRule> rules, String content) {
        for (SmsCodeRule rule : rules) {
            // 验证码的写法变了，但仍有识别码时，也不能跳过核对
            if (!isEmpty(rule.getIdentifierKeyword())
                    && (matches(rule, content)
                    || contains(content, rule.getCompany()) && contains(content, rule.getIdentifierKeyword()))) {
                return rule;
            }
        }
        return null;
    }

    private static String removeIdentifier(SmsCodeRule rule, String content) {
        return isEmpty(rule.getIdentifierKeyword()) ? content
                : WebIdentifierParser.forKeyword(rule.getIdentifierKeyword()).remove(content);
    }

    private static String findCodeByRegex(String regex, String content) {
        try {
            Matcher matcher = Pattern.compile(regex).matcher(content);
            return matcher.find() ? matcher.group() : "";
        } catch (PatternSyntaxException e) {
            return "";
        }
    }

    /**
     * 先取紧跟在关键字后面的内容，再取关键字后面第一个含数字的内容，最后取关键字前面最近的
     */
    private static String findCodeByKeyword(String keyword, String content) {
        String segmented = SegmentedCode.findNextTo("(?i:" + Pattern.quote(keyword) + ")", content);
        if (!segmented.isEmpty()) {
            return segmented;
        }
        int flags = Pattern.CASE_INSENSITIVE;
        Matcher next = Pattern.compile(Pattern.quote(keyword) + SEPARATOR + "(" + CODE + ")", flags).matcher(content);
        while (next.find()) {
            if (hasDigit(next.group(1))) {
                return next.group(1);
            }
        }
        Matcher keywordMatcher = Pattern.compile(Pattern.quote(keyword), flags).matcher(content);
        if (!keywordMatcher.find()) {
            return "";
        }
        String previous = "";
        Matcher matcher = Pattern.compile(CODE).matcher(content);
        while (matcher.find()) {
            if (!hasDigit(matcher.group())) {
                continue;
            }
            if (matcher.start() >= keywordMatcher.end()) {
                return matcher.group();
            }
            if (matcher.end() <= keywordMatcher.start()) {
                previous = matcher.group();
            }
        }
        return previous;
    }

    private static boolean hasDigit(String text) {
        return text.matches(".*[0-9].*");
    }

    private static boolean contains(String content, String keyword) {
        return keyword != null
                && content.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
    }

    private static boolean isEmpty(String text) {
        return text == null || text.isEmpty();
    }
}
