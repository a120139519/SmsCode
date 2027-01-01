package com.github.tianma8023.smscode.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析分段书写的验证码，例如 123-456、1234 5678。返回时去掉中间的符号。
 */
class SegmentedCode {

    /** 两段位数相同；前后还有其他数字时，是电话、卡号或日期，不是验证码 */
    static final String REGEX = "(?<![A-Za-z0-9])(?<![0-9][-‐–. ])"
            + "(?:[0-9]{3}[-‐– ][0-9]{3}|[0-9]{4}[-‐– ][0-9]{4})"
            + "(?![A-Za-z0-9]|[-‐–. ][0-9])";

    private static final String IS = "(?:\\s*(?:is|are)(?![A-Za-z]))?" + SmsRuleParser.SEPARATOR;

    private SegmentedCode() {
    }

    /**
     * 寻找紧邻关键字的分段验证码
     *
     * @param keywordRegex 关键字的正则表达式
     * @return 没有则返回空字符串
     */
    static String findNextTo(String keywordRegex, String content) {
        Matcher matcher = Pattern.compile(REGEX).matcher(content);
        Pattern before = Pattern.compile("(?:" + keywordRegex + ")" + IS + "$");
        Pattern after = Pattern.compile("^[\\s\"”』」)）\\]】]*(?:is your|是|為|为)[^0-9,，.。;；\\n]{0,25}(?:"
                + keywordRegex + ")");
        while (matcher.find()) {
            if (before.matcher(content.substring(0, matcher.start())).find()
                    || after.matcher(content.substring(matcher.end())).find()) {
                return join(matcher.group());
            }
        }
        return "";
    }

    /** 不论位置，寻找第一个分段验证码 */
    static String findAnywhere(String content) {
        Matcher matcher = Pattern.compile(REGEX).matcher(content);
        return matcher.find() ? join(matcher.group()) : "";
    }

    private static String join(String code) {
        return code.replaceAll("[^0-9]", "");
    }
}
