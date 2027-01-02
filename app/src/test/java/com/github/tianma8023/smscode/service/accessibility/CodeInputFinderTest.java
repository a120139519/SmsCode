package com.github.tianma8023.smscode.service.accessibility;

import com.github.tianma8023.smscode.constant.SmsCodeConst;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import static com.github.tianma8023.smscode.service.accessibility.TestNode.button;
import static com.github.tianma8023.smscode.service.accessibility.TestNode.input;
import static com.github.tianma8023.smscode.service.accessibility.TestNode.text;
import static org.junit.Assert.assertEquals;

public class CodeInputFinderTest {

    private final CodeInputFinder mFinder = new CodeInputFinder(
            Pattern.compile(SmsCodeConst.VERIFICATION_KEYWORDS_REGEX), "654321", false);

    private void assertFound(TestNode expected, TestNode... page) {
        for (boolean focusFirst : new boolean[]{true, false}) {
            assertEquals(Collections.singletonList(expected),
                    mFinder.find(Arrays.asList(page), focusFirst, false));
        }
    }

    private void assertNotFound(TestNode... page) {
        for (boolean focusFirst : new boolean[]{true, false}) {
            assertEquals(Collections.emptyList(), mFinder.find(Arrays.asList(page), focusFirst, true));
        }
    }

    @Test
    public void findsByHintOrId() {
        TestNode code = input("請輸入簡訊驗證碼");
        assertFound(code, input("姓名"), input("地址"), code, input("備註"));
        TestNode byId = input().id("otpInput");
        assertFound(byId, input("姓名"), input("地址"), byId);
    }

    @Test
    public void findsByPrecedingLabel() {
        TestNode code = input();
        assertFound(code, text("姓名"), input(), text("請輸入OTP驗證密碼:"), code, button("送出"), text("備註"), input());
    }

    @Test
    public void getCodeButtonIsNotLabel() {
        TestNode code = input();
        assertFound(code, text("簡訊驗證"), text("手機號碼"), input().value("0911000000").focused(),
                button("取得驗證碼"), code);
        assertNotFound(text("簡訊驗證"), text("姓名"), input(), button("取得驗證碼"), input());
    }

    /** 仿照政府网站的申请表单，内容均为虚构 */
    @Test
    public void emailCodeIsNotFilledInCaptcha() {
        CodeInputFinder finder = new CodeInputFinder(
                Pattern.compile(SmsCodeConst.VERIFICATION_KEYWORDS_REGEX), "KpRtWz", true);
        for (String captchaLabel : new String[]{"", "驗證碼"}) {
            for (String codeLabel : new String[]{"", "信件驗證碼", "請輸入驗證碼後點選右方按鈕"}) {
                for (String captchaValue : new String[]{"", "ABCDEF", "123456"}) {
                    TestNode code = input(codeLabel);
                    List<TestNode> page = Arrays.asList(text("步驟3.回到本畫面填入信件驗證碼並按驗證"),
                            text("驗證碼"), input(captchaLabel).value(captchaValue), button("重新產生"),
                            text("聯絡人Email"), input().value("a@example.com"), button("寄送信件驗證碼"),
                            text("請至信箱收取驗證碼"), text("信件驗證碼"), code, button("按此驗證"),
                            text("此欄位必須填寫。"), text("帳戶資訊"), input());
                    assertEquals(Collections.singletonList(code), finder.find(page, false, true));
                }
            }
        }
    }

    @Test
    public void uncertainCodeNeedsPageWaitingForEmail() {
        CodeInputFinder finder = new CodeInputFinder(
                Pattern.compile(SmsCodeConst.VERIFICATION_KEYWORDS_REGEX), "KpRtWz", true);
        TestNode code = input("驗證碼");
        assertEquals(Collections.singletonList(code), finder.findWaiting(Arrays.asList(text("請到信箱收取驗證碼"), code)));
        for (List<TestNode> page : Arrays.asList(
                Arrays.asList(text("已傳送簡訊"), input("驗證碼")),
                Arrays.asList(text("聯絡信箱"), input("簡訊驗證碼")),
                Arrays.asList(text("請到信箱收取驗證碼"), input("驗證碼").value("123456")),
                Arrays.asList(text("寫郵件"), input("主旨")))) {
            assertEquals(Collections.emptyList(), finder.findWaiting(page));
        }
    }

    @Test
    public void readsTypedCodesOnlyFromCodeInputs() {
        List<TestNode> page = Arrays.asList(input("姓名").value("Alice"), input("圖形驗證碼").value("ABCDEF"),
                text("信件驗證碼"), input().value("KpRt-Wz"));
        assertEquals(Collections.singletonList("KpRtWz"), mFinder.findTypedCodes(page));
    }

    @Test
    public void smsCodeFieldIsPreferredToCaptcha() {
        TestNode code = input("簡訊驗證碼");
        assertFound(code, input("驗證碼"), input("手機號碼"), button("取得驗證碼"), code, input("信件驗證碼"));
        assertNotFound(input("驗證碼"), input("驗證碼"));
    }

    @Test
    public void findsSplitInputs() {
        List<TestNode> page = new ArrayList<>();
        page.add(text("請輸入驗證碼"));
        List<TestNode> boxes = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            TestNode box = input().max(i == 0 ? 1 : -1);
            boxes.add(i == 2 ? box.focused() : box);
        }
        page.addAll(boxes);
        page.add(text("重新發送"));
        assertEquals(boxes, mFinder.find(page, true, false));
        assertEquals(boxes, mFinder.find(page, false, false));
        // 数量和验证码位数不同
        page.remove(boxes.get(0));
        assertEquals(Collections.emptyList(), mFinder.find(page, false, false));
    }

    @Test
    public void rejectsOtherCodeFields() {
        assertNotFound(text("驗證"), input("圖形驗證碼"));
        assertNotFound(text("安全認證"), text("信用卡安全碼"), input().focused().numeric());
        assertNotFound(text("身分驗證"), input("登入密碼").focused());
        assertNotFound(text("驗證成功"), input("優惠代碼 Promo code"));
        TestNode sms = input("簡訊驗證碼");
        assertFound(sms, input("圖形驗證碼"), sms);
    }

    @Test
    public void rejectsUnrelatedPages() {
        assertNotFound(input("輸入訊息").focused(), text("你收到驗證了嗎"));
        assertNotFound(text("驗證碼 654321"), input().focused());
        assertNotFound(text("新聞"), input());
        assertNotFound(text("新聞"), input().focused());
        assertNotFound(text("轉帳金額"), input().focused().numeric());
    }

    @Test
    public void singleUnlabelledInputNeedsVerifyPage() {
        TestNode code = input();
        assertFound(code, text("身分驗證"), text("我們已傳送 6 位數字給您"), code);
        // 已有其他内容时不覆盖，旧的验证码则可以
        assertNotFound(text("身分驗證"), input().value("王小明").focused());
        TestNode old = input().value("111111");
        assertFound(old, text("身分驗證"), old);
    }

    @Test
    public void focusedNumericInputIsTrustedOnlyAtFirst() {
        TestNode code = input().focused().numeric();
        List<TestNode> page = Arrays.asList(text("Enter the digits"), code);
        assertEquals(Collections.singletonList(code), mFinder.find(page, true, true));
        assertEquals(Collections.emptyList(), mFinder.find(page, true, false));
    }

    @Test
    public void ambiguousInputsAreNotFilled() {
        assertNotFound(text("身分驗證"), input(), input(), input());
        assertNotFound(input("驗證碼"), input("驗證碼"));
    }

    @Test
    public void findsInputAfterIdentifierOption() {
        TestNode code = input();
        assertEquals(Collections.singletonList(code), mFinder.findAfterOption(Arrays.asList(text("X"), code)));
        assertEquals(Collections.emptyList(), mFinder.findAfterOption(Arrays.asList(input(), input())));
        assertEquals(Collections.emptyList(), mFinder.findAfterOption(Collections.singletonList(input("信用卡安全碼"))));
    }

    /** id 不一定与用途相符，不能盖过页面上看得到的文字 */
    @Test
    public void visibleTextIsPreferredToId() {
        CodeInputFinder finder = new CodeInputFinder(
                java.util.regex.Pattern.compile("驗證碼|Code|code"), "654321", false);
        TestNode code = TestNode.input().id("otpPassword");
        org.junit.Assert.assertEquals(java.util.Collections.singletonList(code), finder.find(java.util.Arrays.asList(
                TestNode.text("圖片"), TestNode.input().id("verifyCode"),
                TestNode.text("簡訊驗證碼"), code), false, false));
        org.junit.Assert.assertEquals(java.util.Collections.singletonList(code), finder.find(java.util.Arrays.asList(
                TestNode.text("分行"), TestNode.input().id("bankCode"),
                TestNode.text("請輸入"), code), false, false));
        TestNode labelled = TestNode.input("驗證碼").id("messageText");
        org.junit.Assert.assertEquals(java.util.Collections.singletonList(labelled), finder.find(java.util.Arrays.asList(
                TestNode.input("卡號"), labelled), false, false));
    }

    @Test
    public void unrelatedInputsDoNotPrompt() {
        CodeInputFinder finder = new CodeInputFinder(java.util.regex.Pattern.compile("驗證碼"), "654321", false);
        TestNode page = TestNode.text("如何完成驗證");
        org.junit.Assert.assertFalse(finder.isCandidatePage(java.util.Arrays.asList(page, TestNode.input("搜尋"))));
        org.junit.Assert.assertFalse(finder.isCandidatePage(java.util.Arrays.asList(page, TestNode.input("輸入訊息"))));
        org.junit.Assert.assertFalse(finder.isCandidatePage(java.util.Arrays.asList(
                page, TestNode.input("內容").value("寫到一半"))));
        org.junit.Assert.assertTrue(finder.isCandidatePage(java.util.Arrays.asList(page, TestNode.input("代號"))));
    }
}
