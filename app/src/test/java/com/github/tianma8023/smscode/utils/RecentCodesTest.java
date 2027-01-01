package com.github.tianma8023.smscode.utils;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RecentCodesTest {

    @Test
    public void onlySameCodeFromSameSenderIsDuplicate() {
        RecentCodes codes = new RecentCodes();
        assertFalse(codes.isDuplicate("A", "1111", 1000));
        assertFalse(codes.isDuplicate("A", "2222", 2000));
        // 第一条短信又从数据库读到一次
        assertTrue(codes.isDuplicate("A", "1111", 3000));
        assertFalse(codes.isDuplicate("B", "1111", 3000));
        assertFalse(codes.isDuplicate("A", "1111", 9000));
    }
}
