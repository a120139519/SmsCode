package com.github.tianma8023.smscode.service.accessibility;

import com.github.tianma8023.smscode.constant.SmsCodeConst;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static com.github.tianma8023.smscode.service.accessibility.TestNode.input;
import static com.github.tianma8023.smscode.service.accessibility.TestNode.text;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class InputMemoryTest {

    private final CodeInputFinder mFinder = new CodeInputFinder(
            Pattern.compile(SmsCodeConst.VERIFICATION_KEYWORDS_REGEX), "654321", false);
    private final Set<String> mSaved = new HashSet<>();
    private final Set<String> mAvoided = new HashSet<>();

    private InputMemory memory(String packageName, String site) {
        return new InputMemory(mSaved, mAvoided, packageName, site);
    }

    private void learn(TestNode... page) {
        List<TestNode> nodes = Arrays.asList(page);
        mSaved.add(memory("app", "a.test").getKey(nodes, mFinder.findTyped(nodes)));
    }

    private void assertFound(TestNode expected, TestNode... page) {
        assertEquals(Collections.singletonList(expected),
                mFinder.findRemembered(Arrays.asList(page), memory("app", "a.test")));
    }

    private void assertNotFound(String packageName, String site, TestNode... page) {
        assertEquals(Collections.emptyList(),
                mFinder.findRemembered(Arrays.asList(page), memory(packageName, site)));
    }

    @Test
    public void remembersTypedInput() {
        learn(text("請輸入內容 59 秒"), input().id("a"), text("代號"), input().id("b").value("654 321"));
        TestNode code = input().id("b");
        assertFound(code, text("請輸入內容 12 秒"), input().id("a"), text("代號"), code);
        assertNotFound("other", "a.test", input().id("a"), text("代號"), code);
        assertNotFound("app", "b.test", input().id("a"), text("代號"), code);
        assertNotFound("app", "a.test", input().id("a"), text("帳號"), code);
        // 已有其他内容时不覆盖
        assertNotFound("app", "a.test", text("代號"), input().id("b").value("王小明"));
    }

    @Test
    public void unlabelledInputNeedsSamePage() {
        learn(input(), input().value("654321"), text("下一步 3"));
        TestNode code = input();
        assertFound(code, input(), code, text("下一步 2"));
        assertNotFound("app", "a.test", input(), input(), text("送出訂單"));
        assertNotFound("app", "a.test", input(), input(), input(), text("下一步 3"));
    }

    @Test
    public void phoneLabelDoesNotBlockRememberedInput() {
        learn(text("已傳送到您的手機 0911000000"), input().id("x").value("654321"));
        TestNode code = input().id("x");
        assertFound(code, text("已傳送到您的手機 0922000000"), code);
    }

    @Test
    public void unsuitableInputsAreNotRemembered() {
        assertNull(mFinder.findTyped(Arrays.asList(text("X"), input("輸入訊息").value("654321"))));
        assertNull(mFinder.findTyped(Arrays.asList(text("X"), input("搜尋").value("654321"))));
        assertNull(mFinder.findTyped(Arrays.asList(input().value("654321"), input().value("654321"))));
        assertNull(mFinder.findTyped(Arrays.asList(text("驗證碼 654321"), input().value("654321"))));
        assertNull(mFinder.findTyped(Arrays.asList(input().value("65432"))));
        TestNode ok = input().value("654321");
        assertSame(ok, mFinder.findTyped(Arrays.asList(text("X"), ok)));
    }

    @Test
    public void findsCorrectionInAnotherInput() {
        TestNode wrong = input("驗證碼").value("654321");
        String filled = memory("app", "a.test").getKey(Arrays.asList(wrong), wrong);
        TestNode right = input("交易代號").value("654-321");
        InputMemory memory = memory("app", "a.test");
        // 不论用户有没有清掉填错的内容
        assertSame(right, mFinder.findCorrection(Arrays.asList(wrong, right), memory, filled));
        assertSame(right, mFinder.findCorrection(Arrays.asList(input("驗證碼"), right), memory, filled));
        assertNull(mFinder.findCorrection(Arrays.asList(wrong, input("交易代號")), memory, filled));
        assertNull(mFinder.findCorrection(Arrays.asList(wrong, input("搜尋").value("654321")), memory, filled));

        mAvoided.add(filled);
        assertEquals(true, memory.isAvoided(Arrays.asList(wrong), wrong));
        assertEquals(false, memory.isAvoided(Arrays.asList(wrong, right), right));
    }

    @Test
    public void focusedOnlyIgnoresLabelledInput() {
        TestNode tapped = input("代號").focused();
        assertEquals(Collections.singletonList(tapped),
                mFinder.findFocusedOnly(Arrays.asList(input("驗證碼"), tapped)));
        assertEquals(Collections.emptyList(), mFinder.findFocusedOnly(Arrays.asList(input("驗證碼"), input("代號"))));
        assertEquals(Collections.emptyList(),
                mFinder.findFocusedOnly(Arrays.asList(input("代號").value("王小明").focused())));
    }
}
