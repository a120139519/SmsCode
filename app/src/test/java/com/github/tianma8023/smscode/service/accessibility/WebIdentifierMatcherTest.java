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
}
