package com.github.tianma8023.smscode.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** 所有短信均为虚构 */
public class WebIdentifierParserTest {

    @Test
    public void parsesIdentifier() {
        assertEquals("QWER", WebIdentifierParser.parse(
                "您的卡網路消費 新台幣TWD 100 元，網頁識別碼 QWER，交易驗證碼 123456 ，請十分鐘內認證。"));
        assertEquals("AB12", WebIdentifierParser.parse("网页识别码：AB12，验证码：123456"));
        assertEquals("ZXCV", WebIdentifierParser.parse("網頁識別碼為【ZXCV】，驗證碼123456"));
    }

    @Test
    public void ordinarySmsHasNoIdentifier() {
        assertNull(WebIdentifierParser.parse(null));
        assertNull(WebIdentifierParser.parse("您的验证码是 123456"));
        assertNull(WebIdentifierParser.parse("您的識別碼 123456"));
    }

    @Test
    public void unclearIdentifierIsUnknown() {
        assertEquals(WebIdentifierParser.UNKNOWN,
                WebIdentifierParser.parse("請核對網頁識別碼，驗證碼 123456"));
        assertEquals(WebIdentifierParser.UNKNOWN,
                WebIdentifierParser.parse("網頁識別碼 QWER，網頁識別碼 ASDF，驗證碼 123456"));
    }

    @Test
    public void stripRemovesIdentifierOnly() {
        assertEquals("消費 123456 元，，交易驗證碼 654321",
                WebIdentifierParser.strip("消費 123456 元，網頁識別碼 QWER，交易驗證碼 654321"));
        assertEquals("您的验证码是 123456", WebIdentifierParser.strip("您的验证码是 123456"));
    }
}
