package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.entity.SmsCodeRule;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

/** 所有短信均为虚构 */
public class SmsRuleParserTest {

    private static List<SmsCodeRule> rule(String company, String identifierKeyword,
                                          String codeKeyword, String codeRegex) {
        SmsCodeRule rule = new SmsCodeRule(company, codeKeyword, codeRegex);
        rule.setIdentifierKeyword(identifierKeyword);
        return Collections.singletonList(rule);
    }

    @Test
    public void readsPlainTextRule() {
        List<SmsCodeRule> rules = rule("測試銀行", "核對代號", "OTP密碼", "");
        String sms = "【測試銀行】消費 123456 元，核對代號：K7Q2，otp密碼為 654321，請勿告知他人";
        assertEquals("K7Q2", SmsRuleParser.parseWebIdentifier(rules, sms));
        assertEquals("654321", SmsRuleParser.parseSmsCode(rules, sms));
    }

    @Test
    public void keywordsAreNotRegularExpressions() {
        List<SmsCodeRule> rules = rule("A+銀行(測試)", "代號*", "密碼?", "");
        String sms = "A+銀行(測試) 代號* QWER 密碼? 654321";
        assertEquals("QWER", SmsRuleParser.parseWebIdentifier(rules, sms));
        assertEquals("654321", SmsRuleParser.parseSmsCode(rules, sms));
    }

    @Test
    public void findsCodeNotRightAfterKeyword() {
        assertEquals("654321", SmsRuleParser.parseSmsCode(rule("測試銀行", "", "動態密碼", ""),
                "測試銀行動態密碼於10分鐘內有效：654321"));
        assertEquals("654321", SmsRuleParser.parseSmsCode(rule("測試銀行", "", "是您的動態密碼", ""),
                "測試銀行：654321 是您的動態密碼"));
        assertEquals("654321", SmsRuleParser.parseSmsCode(rule("測試銀行", "", "驗證碼", ""),
                "測試銀行提醒勿將驗證碼告知他人 9999，驗證碼 654321"));
    }

    @Test
    public void missingIdentifierIsUnknown() {
        List<SmsCodeRule> rules = rule("測試銀行", "核對代號", "驗證碼", "");
        assertEquals(WebIdentifierParser.UNKNOWN,
                SmsRuleParser.parseWebIdentifier(rules, "測試銀行 驗證碼 654321"));
        assertEquals(WebIdentifierParser.UNKNOWN,
                SmsRuleParser.parseWebIdentifier(rules, "測試銀行 核對代號 如下，驗證碼 654321"));
        // 验证码的写法变了，仍要核对识别码
        assertEquals("QWER", SmsRuleParser.parseWebIdentifier(rules, "測試銀行 核對代號 QWER，密碼 654321"));
    }

    @Test
    public void otherSmsKeepsDefaultBehaviour() {
        List<SmsCodeRule> rules = rule("測試銀行", "核對代號", "驗證碼", "");
        assertNull(SmsRuleParser.parseWebIdentifier(rules, "別家 驗證碼 654321"));
        assertEquals("QWER", SmsRuleParser.parseWebIdentifier(rules, "別家 網頁識別碼 QWER，驗證碼 654321"));
        assertEquals("", SmsRuleParser.parseSmsCode(rules, "別家 驗證碼 654321"));
    }

    @Test
    public void oldRegexRuleStillWorks() {
        SmsCodeRule old = new SmsCodeRule("Steam", "口令", "(?<![a-zA-Z0-9])[a-zA-Z0-9]{8}(?![a-zA-Z0-9])");
        SmsCodeRule broken = new SmsCodeRule("Steam", "口令", "[");
        String sms = "[Steam] 動態口令為 x7jH98mx";
        assertEquals("x7jH98mx", SmsRuleParser.parseSmsCode(Arrays.asList(broken, old), sms));
        assertNull(SmsRuleParser.parseWebIdentifier(Arrays.asList(broken, old), sms));
        assertFalse(SmsRuleParser.matches(old, "驗證碼 654321"));
    }
}
