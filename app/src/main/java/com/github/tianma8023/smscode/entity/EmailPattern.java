package com.github.tianma8023.smscode.entity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 某个寄件人写验证码的方式，由用户手动输入过一次的验证码得知。
 * 只保存验证码前面的几个字和它的格式，不含验证码。
 */
public class EmailPattern {

    private static final int MAX_BEFORE = 12;

    private final String mSender;
    /** 验证码前面的文字 */
    private final String mBefore;
    /** 验证码格式的正则表达式，例如 [A-Za-z]{6} */
    private final String mShape;

    private EmailPattern(String sender, String before, String shape) {
        mSender = sender;
        mBefore = before;
        mShape = shape;
    }

    /**
     * @param content 已统一字符格式的信件内容
     * @param typed   用户输入的验证码
     * @return 信里没有这个验证码，或前面没有文字可以辨认时返回 null
     */
    public static EmailPattern learn(String sender, String content, String typed) {
        if (!typed.matches("[A-Za-z0-9]{4,10}")) {
            return null;
        }
        String text = collapse(content);
        Matcher matcher = Pattern.compile("(?<![A-Za-z0-9])" + typed.replaceAll("(?<=.)(?=.)", "[- ]?")
                + "(?![A-Za-z0-9])").matcher(text);
        while (matcher.find()) {
            String before = text.substring(Math.max(0, matcher.start() - MAX_BEFORE), matcher.start())
                    .replaceAll("^.*[0-9]", ""); // 数字每次都可能不同
            if (before.replaceAll("[^\\p{L}]", "").length() >= 2) {
                return new EmailPattern(collapse(sender), before, getShape(matcher.group()));
            }
        }
        return null;
    }

    private static String getShape(String code) {
        String letters = code.matches("[^a-z]*[A-Z][^a-z]*") ? "A-Z" : code.matches("[^A-Z]*[a-z][^A-Z]*") ? "a-z"
                : code.matches(".*[A-Za-z].*") ? "A-Za-z" : "";
        String digits = code.matches(".*[0-9].*") ? "0-9" : "";
        StringBuilder shape = new StringBuilder();
        for (String part : code.split("[- ]")) {
            shape.append(shape.length() == 0 ? "" : "[- ]").append('[').append(letters).append(digits)
                    .append("]{").append(part.length()).append('}');
        }
        return shape.toString();
    }

    /**
     * @return 没有则为空字符串
     */
    public String findCode(String sender, String content) {
        if (!mSender.equals(collapse(sender))) {
            return "";
        }
        Matcher matcher = Pattern.compile(Pattern.quote(mBefore) + "(" + mShape + ")(?![A-Za-z0-9])")
                .matcher(collapse(content));
        return matcher.find() ? matcher.group(1).replaceAll("[- ]", "") : "";
    }

    private static String collapse(String text) {
        return text.replaceAll("\\s+", " ");
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof EmailPattern && o.toString().equals(toString());
    }

    @Override
    public int hashCode() {
        return toString().hashCode();
    }

    @Override
    public String toString() {
        return mSender + "\t" + mBefore + "\t" + mShape;
    }

    /**
     * @return 格式不正确时返回 null
     */
    public static EmailPattern parse(String line) {
        String[] parts = line.split("\t", -1);
        return parts.length == 3 ? new EmailPattern(parts[0], parts[1], parts[2]) : null;
    }
}
