package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.constant.SmsCodeConst;
import com.github.tianma8023.smscode.entity.SmsCodeRule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 根据一条短信，以及用户指出的验证码和识别码，产生短信规则
 */
public class SmsRuleGenerator {

    /** 短信中可能是验证码或识别码的一段内容 */
    public static class Token {
        public final String text;
        final int start;
        final int end;

        Token(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Token && text.equals(((Token) o).text) && start == ((Token) o).start;
        }

        @Override
        public int hashCode() {
            return text.hashCode() * 31 + start;
        }

        @Override
        public String toString() {
            return text + "@" + start;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("(?<![A-Za-z0-9])[A-Za-z0-9]{2,12}(?![A-Za-z0-9])");

    /** 金额、日期、时间、卡号末几码、网址等，不会是验证码或识别码 */
    private static final Pattern BEFORE_OTHER = Pattern.compile(
            "(?:\\d[,.:/-]|[$＄¥]\\s*|(?:TWD|NTD?|USD|CNY|RMB)[$＄\\s]*|末[四4三3]?[碼码]\\s*|尾[號号]\\s*|[./@-])$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AFTER_OTHER = Pattern.compile(
            "^(?:[,.:/-]\\d|\\s*(?:元|圓|圆|塊|块|分[鐘钟]|秒|小時|小时|年|月|日|[點点])|[./@-][A-Za-z0-9])");
    private static final Pattern COMMON_WORD = Pattern.compile(
            "TWD|NTD?|USD|CNY|RMB|OTP|SMS|APP|ATM|VISA|JCB|LINE|PIN|ID|https?|www|com", Pattern.CASE_INSENSITIVE);

    private static final Pattern CODE_KEYWORD = Pattern.compile(
            SmsCodeConst.VERIFICATION_KEYWORDS_REGEX + "|" + SmsCodeConst.EXTRA_KEYWORDS_REGEX);

    private static final Pattern BRACKETS = Pattern.compile("【([^】]{2,20})】|\\[([^\\]]{2,20})\\]");
    private static final Pattern BANK = Pattern.compile(
            "([\\u4e00-\\u9fa5&&[^您的在於于以用為为由是]]{2,6}?)(?:商業銀行|商业银行|銀行|银行|商銀|信用卡|金融卡|簽帳卡|簽帳金融卡|卡)");
    /** 不是银行名称的文字 */
    private static final Pattern NOT_BANK = Pattern.compile("本行|貴行|消費|消费|交易|使用|持|刷|綁|绑");

    private static final String DELIMITERS = ",，。;；!！?？、\n\r【】[]()（）「」『』\"“”'《》<>|";
    private static final int MAX_KEYWORD_LENGTH = 20;

    private SmsRuleGenerator() {
    }

    /**
     * @return 可能是验证码的内容，最可能的排在最前面
     */
    public static List<Token> findCodes(String sms) {
        List<Token> likely = new ArrayList<>();
        List<Token> others = new ArrayList<>();
        for (Token token : findTokens(sms)) {
            int length = token.text.length();
            if (length < 4 || length > 10 || !token.text.matches(".*[0-9].*")) {
                continue;
            }
            (CODE_KEYWORD.matcher(textBefore(sms, token)).find() ? likely : others).add(token);
        }
        likely.addAll(others);
        return likely;
    }

    /**
     * @return 可能是识别码的内容，最可能的排在最前面
     */
    public static List<Token> findIdentifiers(String sms, Token code) {
        String known = WebIdentifierParser.parse(sms);
        List<Token> result = new ArrayList<>();
        for (Token token : findTokens(sms)) {
            if (token.text.equals(code.text) || keywordBefore(sms, token).isEmpty()) {
                continue;
            }
            result.add(token.text.equals(known) ? 0 : result.size(), token);
        }
        return result;
    }

    /**
     * 产生规则，并确认它能从这条短信取出同样的内容。
     *
     * @param identifier 短信没有识别码时为 null
     * @return 无法产生时返回 null；认不出银行名称时，规则的 company 为空字符串
     */
    public static SmsCodeRule generate(String sms, Token code, Token identifier) {
        String identifierKeyword = "";
        if (identifier != null) {
            identifierKeyword = keywordBefore(sms, identifier);
            if (identifierKeyword.isEmpty()
                    || !identifier.text.equals(WebIdentifierParser.forKeyword(identifierKeyword).find(sms))) {
                return null;
            }
        }
        String company = findCompany(sms);
        for (String keyword : codeKeywords(sms, code)) {
            SmsCodeRule rule = new SmsCodeRule(company, keyword, "");
            rule.setName(company);
            rule.setIdentifierKeyword(identifierKeyword);
            if (code.text.equals(SmsRuleParser.parseSmsCode(Collections.singletonList(rule), sms))) {
                return rule;
            }
        }
        return null;
    }

    /** 可以用来找到验证码的文字，优先使用较短且常见的，因为每条短信的其他文字可能不同 */
    private static List<String> codeKeywords(String sms, Token code) {
        List<String> result = new ArrayList<>();
        String before = keywordBefore(sms, code);
        String after = firstPart(sms.substring(code.end));
        for (String text : new String[]{before, after}) {
            Matcher matcher = CODE_KEYWORD.matcher(text);
            while (matcher.find()) {
                result.add(0, matcher.group());
            }
        }
        result.add(before);
        result.add(after);
        result.removeAll(Collections.singleton(""));
        return result;
    }

    private static List<Token> findTokens(String sms) {
        List<Token> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(sms);
        while (matcher.find()) {
            String text = matcher.group();
            if (!BEFORE_OTHER.matcher(sms.substring(0, matcher.start())).find()
                    && !AFTER_OTHER.matcher(sms.substring(matcher.end())).find()
                    && !COMMON_WORD.matcher(text).matches()
                    && !text.matches("[A-Z]?[a-z]+")) {
                tokens.add(new Token(text, matcher.start(), matcher.end()));
            }
        }
        return tokens;
    }

    private static String textBefore(String sms, Token token) {
        return sms.substring(Math.max(0, token.start - MAX_KEYWORD_LENGTH), token.start);
    }

    /** 紧接在内容前面的文字，不含数字和标点 */
    private static String keywordBefore(String sms, Token token) {
        String before = sms.substring(0, token.start).replaceFirst(SmsRuleParser.SEPARATOR + "$", "");
        int start = before.length();
        while (start > 0 && before.length() - start < MAX_KEYWORD_LENGTH && isKeywordChar(before.charAt(start - 1))) {
            start--;
        }
        return before.substring(start).trim();
    }

    /** 紧接在验证码后面的文字，例如"是您的动态密码" */
    private static String firstPart(String text) {
        text = text.replaceFirst("^[\\s\"”』」)）\\]】]+", "");
        int end = 0;
        while (end < text.length() && end < MAX_KEYWORD_LENGTH && isKeywordChar(text.charAt(end))) {
            end++;
        }
        return text.substring(0, end).trim();
    }

    private static boolean isKeywordChar(char c) {
        return DELIMITERS.indexOf(c) < 0 && !(c >= '0' && c <= '9');
    }

    private static String findCompany(String sms) {
        Matcher brackets = BRACKETS.matcher(sms);
        while (brackets.find()) {
            String name = brackets.group(1) != null ? brackets.group(1) : brackets.group(2);
            if (!name.matches(".*[0-9].*")) {
                return name.trim();
            }
        }
        Matcher bank = BANK.matcher(sms);
        while (bank.find()) {
            if (!NOT_BANK.matcher(bank.group()).find()) {
                return bank.group(1);
            }
        }
        return "";
    }
}
