package com.github.tianma8023.smscode.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** 所有邮件均为虚构 */
public class EmailCodeParserTest {

    private static void assertCode(String expected, String email) {
        assertEquals(expected, EmailCodeParser.parse(email));
    }

    @Test
    public void findsCode() {
        assertCode("123456", "Example\nYour verification code is 123456\nIt expires in 10 minutes. © 2027 Example");
        assertCode("123456", "Example\n123456 is your login code");
        assertCode("123456", "Example\nEnter this one-time code within 10 minutes: 123-456");
        assertCode("F4K2Q", "Example\nHere is the access code you need: F4K2Q");
        assertCode("123456", "Example\nYour Example code is 123456");
        assertCode("123456", "範例商店\n登入驗證碼\n您好，請輸入 123456 完成登入，10 分鐘內有效");
        assertCode("2045", "範例商店\n您的驗證碼是 2045");
        assertCode("123456", "Example\nG-123456 is your verification code");
    }

    @Test
    public void findsLetterCode() {
        assertCode("KpRtWz", "範例入口網\n請回填信件驗證碼\n您的信件驗證碼為:KpRtWz");
        assertCode("KpRtWz", "範例入口網\n請回填信件驗證碼 您的信件驗證碼為:KpRtWz 請於 10 分鐘內輸入，客服 12345678");
        assertCode("KPRTWZ", "範例入口網\n您的驗證碼是 KPRTWZ。");
        assertCode("kprtwz", "範例入口網\n您的驗證碼：kprtwz");
        assertCode("Kp4tWz", "範例入口網\n驗證碼【Kp4tWz】");
        assertCode("KpRtWz", "Example\nYour verification code is: KpRtWz");
        assertCode("KpRtWz", "Example\nYour Example code is KpRtWz. It expires in 10 minutes.");
    }

    @Test
    public void wordsAreNotCodes() {
        assertCode("", "Example\nYour verification code is below");
        assertCode("", "Example\nYour verification code is INVALID");
        assertCode("", "EXAMPLE\nYOUR VERIFICATION CODE IS MISSING");
        assertCode("", "Example\nYour verification code: PayPal account");
        assertCode("", "Example\nYour security code is 30mins old");
        assertCode("", "範例商店\n驗證碼 iPhone 使用者請注意");
        assertCode("", "範例商店\n安全碼：Google 帳戶說明");
        assertCode("", "範例商店\n驗證碼是 https://example.com");
        assertCode("123456", "Example\nVerification code: GitHub 123456");
        assertCode("123456", "範例商店\n您的驗證碼為:123456");
    }

    @Test
    public void ignoresOtherEmails() {
        assertCode("", "範例商店\n訂單編號 12345678 已出貨，金額 NT$1234");
        assertCode("", "Example\nUse promo code SAVE2027 for 20% off");
        assertCode("", "範例商店\n優惠碼 123456，驗證碼請勿外流");
        assertCode("", "王小明\n明天 1430 開會，地點在 12345 會議室");
        assertCode("", "Example\nReview the source code in ticket 123456");
        assertCode("", "Example\nYour verification code has expired. Order #123456");
        assertCode("", "Example\nWe never ask for your password or verification code.");
    }
}
