package com.github.tianma8023.smscode.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析短信中的"网页识别码"。
 * 银行会在短信和付款网页上显示同一个识别码，供用户核对网页真伪，它不是验证码。
 */
public class WebIdentifierParser {

    /** 短信提到了网页识别码，但无法确定其内容 */
    public static final String UNKNOWN = "";

    private static final String KEYWORD =
            "(?:網頁|网页|頁面|页面|網站|网站)(?:識別|识别|辨識|辨识)(?:碼|码)";

    private static final Pattern KEYWORD_PATTERN = Pattern.compile(KEYWORD);

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile(
            KEYWORD + "\\s*(?:為|为|是)?\\s*[:：]?\\s*[\\[【「『(（]?\\s*"
                    + "([A-Za-z0-9]{3,8})(?![A-Za-z0-9])");

    private WebIdentifierParser() {
    }

    /**
     * @return 识别码；短信没有提到识别码时返回 null；提到了但无法确定内容时返回 {@link #UNKNOWN}
     */
    public static String parse(String content) {
        if (content == null || !KEYWORD_PATTERN.matcher(content).find()) {
            return null;
        }
        String identifier = UNKNOWN;
        Matcher matcher = IDENTIFIER_PATTERN.matcher(content);
        while (matcher.find()) {
            String current = matcher.group(1);
            if (!identifier.isEmpty() && !identifier.equals(current)) {
                return UNKNOWN; // 出现多个不同的识别码，无法判断
            }
            identifier = current;
        }
        return identifier;
    }

    /**
     * 去掉短信中的网页识别码，避免它的关键字和内容干扰验证码的解析
     */
    public static String strip(String content) {
        String result = IDENTIFIER_PATTERN.matcher(content).replaceAll("");
        return KEYWORD_PATTERN.matcher(result).replaceAll("");
    }
}
