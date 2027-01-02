package com.github.tianma8023.smscode.service.accessibility;

import org.junit.Test;

import java.util.Arrays;

import static com.github.tianma8023.smscode.service.accessibility.TestNode.input;
import static com.github.tianma8023.smscode.service.accessibility.TestNode.radio;
import static com.github.tianma8023.smscode.service.accessibility.TestNode.text;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class WebIdentifierMatcherTest {

    private static WebIdentifierMatcher.Match<TestNode> match(String identifier, TestNode... nodes) {
        return WebIdentifierMatcher.match(Arrays.asList(nodes), identifier);
    }

    @Test
    public void matchesLabelledRadioAndSkipsAddressBar() {
        TestNode option = radio("QWER"), code = input();
        WebIdentifierMatcher.Match<TestNode> m = match("QWER",
                input(), text("請選擇正確的網頁識別碼:"), radio("ASDF"), text("ASDF"),
                option, text("QWER"), text("請輸入驗證密碼:"), code);
        assertSame(option, m.option);
        assertSame(code, m.nodesAfterOption.get(m.nodesAfterOption.size() - 1));
    }

    @Test
    public void matchesTextAfterUnlabelledRadio() {
        TestNode option = radio("");
        WebIdentifierMatcher.Match<TestNode> m = match("QWER",
                text("請選擇正確的網頁識別碼:"), radio(""), text("ASDF"),
                option, text("\u00a0ＱWER "), input());
        assertSame(option, m.option);
    }

    @Test
    public void rejectsDifferentSimilarOrDuplicateOptions() {
        assertNull(match("QWER", radio("ASDF"), radio("ZXCV"), input()));
        assertNull(match("QWER", radio("QWERT"), radio("qwer"), input()));
        assertNull(match("QWER", radio("QWER"), radio("QWER"), input()));
        assertNull(match("QWER", text("QWER"), input()));
    }

    @Test
    public void rejectsLabelsPlacedBeforeRadios() {
        assertNull(match("QWER", text("ASDF"), radio(""), text("QWER"), radio(""), input()));
    }

    @Test
    public void ignoresRadiosOfThePageBehind() {
        TestNode option = radio("");
        assertSame(option, match("QWER",
                text("VISA"), radio(""), text("PayPal"), radio(""), text("卡號"), input(),
                text("請選擇正確的網頁識別碼:"), radio(""), text("ASDF"), option, text("QWER"), input()).option);
        assertNull(match("QWER",
                text("付款方式"), radio("信用卡"), text("請選擇"), input(),
                text("ASDF"), radio(""), text("QWER"), radio(""), text("送出"), input()));
    }

    @Test
    public void nodesNearOptionExcludeThePageBehind() {
        TestNode option = radio("").depth(6);
        TestNode code = input().depth(6);
        WebIdentifierMatcher.Match<TestNode> m = match("QWER",
                option, text("QWER").depth(6), text("請輸入驗證密碼:").depth(5), code, text("送出").depth(6),
                text("安全碼").depth(3), input().depth(3));
        assertSame(code, m.nodesNearOption.get(m.nodesNearOption.size() - 2));
        org.junit.Assert.assertEquals(4, m.nodesNearOption.size());
        org.junit.Assert.assertEquals(6, m.nodesAfterOption.size());
    }

    @Test
    public void unrelatedRadioButtonsAreNotOptions() {
        org.junit.Assert.assertFalse(WebIdentifierMatcher.hasOptions(java.util.Arrays.asList(
                TestNode.text("主題"), TestNode.radio("淺色"), TestNode.radio("深色"))));
        org.junit.Assert.assertFalse(WebIdentifierMatcher.hasOptions(java.util.Arrays.asList(
                TestNode.text("網頁識別碼"), TestNode.input())));
        org.junit.Assert.assertTrue(WebIdentifierMatcher.hasOptions(java.util.Arrays.asList(
                TestNode.radio("ASDF"), TestNode.radio("ZXCV"))));
        org.junit.Assert.assertTrue(WebIdentifierMatcher.hasOptions(java.util.Arrays.asList(
                TestNode.radio(""), TestNode.text("ASDF"))));
        org.junit.Assert.assertTrue(WebIdentifierMatcher.hasOptions(java.util.Arrays.asList(
                TestNode.radio("選項一"), TestNode.input())));
    }
}
