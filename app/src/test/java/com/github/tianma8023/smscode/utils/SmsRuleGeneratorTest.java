package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.entity.SmsCodeRule;
import com.github.tianma8023.smscode.utils.SmsRuleGenerator.Token;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** 所有短信均为虚构 */
public class SmsRuleGeneratorTest {

    private static SmsCodeRule generate(String sms, String code, String identifier) {
        List<Token> codes = SmsRuleGenerator.findCodes(sms);
        assertEquals(sms, code, codes.get(0).text);
        List<Token> identifiers = SmsRuleGenerator.findIdentifiers(sms, codes.get(0));
        if (identifier != null) {
            assertEquals(sms, identifier, identifiers.get(0).text);
        }
        SmsCodeRule rule = SmsRuleGenerator.generate(sms, codes.get(0), identifier == null ? null : identifiers.get(0));
        assertNotNull(sms, rule);
        return rule;
    }

    /** 产生的规则要能用在同一银行的下一条短信 */
    private static void assertReusable(SmsCodeRule rule, String nextSms, String code, String identifier) {
        List<SmsCodeRule> rules = Collections.singletonList(rule);
        assertEquals(code, SmsRuleParser.parseSmsCode(rules, nextSms));
        assertEquals(identifier, SmsRuleParser.parseWebIdentifier(rules, nextSms));
    }

    @Test
    public void cardPaymentWithIdentifier() {
        String sms = "提防詐騙！勿輕易提供密碼，您測試卡網路消費 新台幣TWD 1,234 元，核對代號 QWER，交易驗證碼 654321 ，請十分鐘內認證。";
        SmsCodeRule rule = generate(sms, "654321", "QWER");
        assertEquals("測試", rule.getCompany());
        assertEquals("核對代號", rule.getIdentifierKeyword());
        assertEquals("驗證碼", rule.getCodeKeyword());
        assertReusable(rule, "提防詐騙！您測試卡網路消費 新台幣TWD 88 元，核對代號 ZX12，交易驗證碼 112233 ，請十分鐘內認證。",
                "112233", "ZX12");
    }

    @Test
    public void bracketedSenderAndUnknownKeyword() {
        SmsCodeRule rule = generate("【測試商店】您的取件數字：8812，有效10分鐘", "8812", null);
        assertEquals("測試商店", rule.getCompany());
        assertEquals("您的取件數字", rule.getCodeKeyword());
        assertReusable(rule, "【測試商店】您的取件數字：9907，有效10分鐘", "9907", null);
    }

    @Test
    public void codeBeforeKeywordOrFarFromIt() {
        SmsCodeRule before = generate("654321 是您的測試銀行動態密碼，請勿告知他人", "654321", null);
        assertEquals("測試", before.getCompany());
        assertReusable(before, "112233 是您的測試銀行動態密碼，請勿告知他人", "112233", null);
        SmsCodeRule far = generate("測試銀行OTP密碼於10分鐘內有效：654321", "654321", null);
        assertReusable(far, "測試銀行OTP密碼於10分鐘內有效：112233", "112233", null);
    }

    @Test
    public void amountsDatesAndCardNumbersAreNotCodes() {
        String sms = "測試銀行 2027/01/01 12:30 卡號末四碼1234 消費 NT$5678，密語 7KQ29 網址 test.example.com/a1b2c3";
        List<Token> codes = SmsRuleGenerator.findCodes(sms);
        assertEquals(codes.toString(), 1, codes.size());
        assertEquals("7KQ29", codes.get(0).text);
        assertTrue(SmsRuleGenerator.findCodes("測試銀行提醒您繳款").isEmpty());
    }

    @Test
    public void englishSmsNeedsCompany() {
        SmsCodeRule rule = generate("Your login number is 654321. Do not share it.", "654321", null);
        assertEquals("", rule.getCompany());
        assertEquals("Your login number is", rule.getCodeKeyword());
    }
}
