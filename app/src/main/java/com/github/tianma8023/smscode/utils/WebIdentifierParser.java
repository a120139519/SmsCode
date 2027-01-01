package com.github.tianma8023.smscode.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析短信中的"网页识别码"。
 * 银行会在短信和付款网页上显示同一个识别码，供用户核对网页真伪，它不是验证码。
 */
public class WebIdentifierParser {

    /** 短信应有网页识别码，但无法确定其内容 */
    public static final String UNKNOWN = "";

    /** 内置的识别码关键字，不需要自定义规则也能识别 */
    private static final WebIdentifierParser DEFAULT = new WebIdentifierParser(
            "(?:網頁|网页|頁面|页面|網站|网站)(?:識別|识别|辨識|辨识)(?:碼|码)");

    private final Pattern mKeywordPattern;
    private final Pattern mIdentifierPattern;

    private WebIdentifierParser(String keywordRegex) {
        mKeywordPattern = Pattern.compile(keywordRegex, Pattern.CASE_INSENSITIVE);
        mIdentifierPattern = Pattern.compile(keywordRegex + SmsRuleParser.SEPARATOR
                + "([A-Za-z0-9]{2,12})(?!-?[A-Za-z0-9])", Pattern.CASE_INSENSITIVE);
    }

    /**
     * @param keyword 识别码前面的文字，不是正则表达式
     */
    static WebIdentifierParser forKeyword(String keyword) {
        return new WebIdentifierParser(Pattern.quote(keyword));
    }

    /**
     * 使用内置关键字解析
     *
     * @return 识别码；短信没有提到识别码时返回 null；提到了但无法确定内容时返回 {@link #UNKNOWN}
     */
    public static String parse(String content) {
        return content == null ? null : DEFAULT.find(content);
    }

    /**
     * 使用内置关键字，去掉短信中的网页识别码，避免它干扰验证码的解析
     */
    public static String strip(String content) {
        return DEFAULT.remove(content);
    }

    String find(String content) {
        if (!mKeywordPattern.matcher(content).find()) {
            return null;
        }
        String identifier = UNKNOWN;
        Matcher matcher = mIdentifierPattern.matcher(content);
        while (matcher.find()) {
            String current = matcher.group(1);
            if (!identifier.isEmpty() && !identifier.equals(current)) {
                return UNKNOWN; // 出现多个不同的识别码，无法判断
            }
            identifier = current;
        }
        return identifier;
    }

    String remove(String content) {
        String result = mIdentifierPattern.matcher(content).replaceAll("");
        return mKeywordPattern.matcher(result).replaceAll("");
    }
}
