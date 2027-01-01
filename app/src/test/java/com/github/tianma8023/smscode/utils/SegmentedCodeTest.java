package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.constant.SmsCodeConst;
import com.github.tianma8023.smscode.entity.SmsCodeRule;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;

/** 所有短信均为虚构 */
public class SegmentedCodeTest {

    private static final String KEYWORDS = SmsCodeConst.VERIFICATION_KEYWORDS_REGEX
            + "|" + SmsCodeConst.EXTRA_KEYWORDS_REGEX;

    private static void assertCode(String expected, String sms) {
        assertEquals(expected, SegmentedCode.findNextTo(KEYWORDS, sms));
    }

    @Test
    public void joinsSegments() {
        assertCode("123456", "Your Example code is 123-456. Valid until 2027");
        assertCode("123456", "您的驗證碼為：123-456，請勿告知他人");
        assertCode("12345678", "驗證碼 1234 5678");
        assertCode("123456", "123-456 is your Example verification code");
        assertCode("123456", "123 456 是您的验证码");
    }

    @Test
    public void ignoresOtherNumbers() {
        assertCode("", "驗證碼 654321，客服 123-456");
        assertCode("", "安全碼 0800-123-456");
        assertCode("", "驗證碼 123-456-789");
        assertCode("", "驗證碼 2027-01-01");
        assertEquals("", SegmentedCode.findAnywhere("電話 02-123-456，卡號 1234-5678-1234-5678"));
    }

    @Test
    public void worksWithCustomRule() {
        SmsCodeRule rule = new SmsCodeRule("測試銀行", "otp密碼", "");
        assertEquals("123456", SmsRuleParser.parseSmsCode(Collections.singletonList(rule),
                "【測試銀行】消費 9999 元，OTP密碼：123-456"));
    }
}
