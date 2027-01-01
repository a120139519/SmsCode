package com.github.tianma8023.smscode.utils;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 记住最近处理过的验证码，只放在内存里，用来避免重复处理同一条短信
 */
public class RecentCodes {

    private static final long DUPLICATE_INTERVAL = 5000;
    private static final long KEEP_TIME = 60000;

    private final Map<String, Long> mDates = new HashMap<>();

    /**
     * @return 同一发件人在 5 秒内是否已有相同的验证码
     */
    public synchronized boolean isDuplicate(String sender, String code, long date) {
        Iterator<Long> dates = mDates.values().iterator();
        while (dates.hasNext()) {
            if (Math.abs(date - dates.next()) > KEEP_TIME) {
                dates.remove();
            }
        }
        Long last = mDates.put(sender + "\n" + code, date);
        return last != null && Math.abs(date - last) <= DUPLICATE_INTERVAL;
    }
}
