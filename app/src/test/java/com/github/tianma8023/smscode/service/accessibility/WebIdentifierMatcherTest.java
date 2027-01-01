package com.github.tianma8023.smscode.service.accessibility;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class WebIdentifierMatcherTest {

    private static class Node implements WebIdentifierMatcher.PageNode {
        final String type, label;
        final boolean hint;

        Node(String type, String label, boolean hint) {
            this.type = type;
            this.label = label;
            this.hint = hint;
        }

        @Override
        public String getLabel() {
            return label;
        }

        @Override
        public boolean isRadioButton() {
            return "radio".equals(type);
        }

        @Override
        public boolean isEditable() {
            return "input".equals(type);
        }

        @Override
        public boolean hasCodeHint() {
            return hint;
        }
    }

    private static Node radio(String label) {
        return new Node("radio", label, false);
    }

    private static Node text(String label) {
        return new Node("text", label, false);
    }

    private static Node input() {
        return new Node("input", "", false);
    }

    private static WebIdentifierMatcher.Match<Node> match(String identifier, Node... nodes) {
        return WebIdentifierMatcher.match(Arrays.asList(nodes), identifier);
    }

    @Test
    public void matchesLabelledRadioAndSkipsAddressBar() {
        Node option = radio("QWER"), code = input();
        WebIdentifierMatcher.Match<Node> m = match("QWER",
                input(), text("請選擇正確的網頁識別碼:"), radio("ASDF"), text("ASDF"),
                option, text("QWER"), text("請輸入驗證密碼:"), code);
        assertSame(option, m.option);
        assertSame(code, m.input);
    }

    @Test
    public void matchesTextAfterUnlabelledRadio() {
        Node option = radio(null);
        WebIdentifierMatcher.Match<Node> m = match("QWER",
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
    public void choosesInputOnlyWhenUnambiguous() {
        assertNull(match("QWER", radio("QWER"), input(), input()).input);
        assertNull(match("QWER", input(), radio("QWER")).input);
        Node code = new Node("input", "", true);
        assertSame(code, match("QWER", radio("QWER"), input(), code).input);
    }
}
