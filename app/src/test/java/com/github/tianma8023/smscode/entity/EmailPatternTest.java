package com.github.tianma8023.smscode.entity;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

public class EmailPatternTest {

    private static final String MAIL = "範例花店\n感謝您\n第 3 組暗號是 apple 喔，24 小時有效";

    @Test
    public void learnsFromTypedCode() {
        EmailPattern pattern = EmailPattern.learn("範例花店", MAIL, "apple");
        assertFalse(pattern.toString().contains("apple"));
        pattern = EmailPattern.parse(pattern.toString());
        assertEquals("grape", pattern.findCode("範例花店", "範例花店\n感謝您 第 8 組暗號是 grape 喔"));
        assertEquals("", pattern.findCode("範例花店", "範例花店\n新品上市，暗號是 pineapple 喔"));
        assertEquals("", pattern.findCode("其他", "第 8 組暗號是 grape 喔"));
    }

    @Test
    public void learnsSegmentedCode() {
        EmailPattern pattern = EmailPattern.learn("Example", "Example\nTicket words: K7Q-2MX", "K7Q2MX");
        assertEquals("ABC123", pattern.findCode("Example", "Example\nTicket words: ABC-123"));
    }

    @Test
    public void ignoresWhatIsNotInTheEmail() {
        assertNull(EmailPattern.learn("範例花店", MAIL, "melon"));
        assertNull(EmailPattern.learn("範例花店", MAIL, "appl"));
        assertNull(EmailPattern.learn("1", "apple", "apple"));
    }
}
