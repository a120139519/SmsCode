package com.github.tianma8023.smscode.utils;

import android.content.Context;
import android.text.TextUtils;

import com.github.tianma8023.smscode.constant.PrefConst;
import com.github.tianma8023.smscode.entity.EmailPattern;
import com.github.tianma8023.smscode.entity.FillRecord;
import com.github.tianma8023.smscode.entity.SiteProfile;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 保存填入记录和各网站的设置，越新的越前面。不含验证码和短信内容。
 */
public class FillHistory {

    private static final int MAX_RECORDS = 50;
    private static final int MAX_SITES = 100;
    private static final int MAX_EMAIL_PATTERNS = 50;

    private FillHistory() {
    }

    public static synchronized List<FillRecord> getRecords(Context context) {
        List<FillRecord> records = new ArrayList<>();
        for (String line : load(context, PrefConst.FILL_RECORDS)) {
            FillRecord record = FillRecord.parse(line);
            if (record != null) {
                records.add(record);
            }
        }
        return records;
    }

    public static synchronized void addRecord(Context context, FillRecord record) {
        List<FillRecord> records = getRecords(context);
        records.add(0, record);
        save(context, PrefConst.FILL_RECORDS, records.subList(0, Math.min(records.size(), MAX_RECORDS)));
    }

    public static synchronized void clearRecords(Context context) {
        PreferenceUtils.putString(context, PrefConst.FILL_RECORDS, "");
    }

    public static synchronized List<SiteProfile> getSites(Context context) {
        List<SiteProfile> sites = new ArrayList<>();
        for (String line : load(context, PrefConst.FILL_SITES)) {
            SiteProfile site = SiteProfile.parse(line);
            if (site != null) {
                sites.add(site);
            }
        }
        return sites;
    }

    /**
     * @return 没有记录过时返回一份默认的设置
     */
    public static synchronized SiteProfile getSite(Context context, String packageName, String site) {
        for (SiteProfile profile : getSites(context)) {
            if (profile.matches(packageName, site)) {
                return profile;
            }
        }
        return new SiteProfile(packageName, site);
    }

    public static synchronized void saveSite(Context context, SiteProfile profile) {
        List<SiteProfile> sites = getSites(context);
        remove(sites, profile);
        sites.add(0, profile);
        if (sites.size() > MAX_SITES) {
            // 优先保留用户自己设置过的
            int index = sites.size() - 1;
            while (index > 0 && sites.get(index).action != SiteProfile.Action.AUTO) {
                index--;
            }
            sites.remove(index > 0 ? index : sites.size() - 1);
        }
        save(context, PrefConst.FILL_SITES, sites);
    }

    public static synchronized void removeSite(Context context, SiteProfile profile) {
        List<SiteProfile> sites = getSites(context);
        remove(sites, profile);
        save(context, PrefConst.FILL_SITES, sites);
    }

    public static synchronized void clearSites(Context context) {
        PreferenceUtils.putString(context, PrefConst.FILL_SITES, "");
        PreferenceUtils.putString(context, PrefConst.EMAIL_PATTERNS, "");
    }

    /**
     * 用记住的写法寻找验证码
     *
     * @return 没有则为空字符串
     */
    public static synchronized String findEmailCode(Context context, String sender, String content) {
        for (String line : load(context, PrefConst.EMAIL_PATTERNS)) {
            EmailPattern pattern = EmailPattern.parse(line);
            String code = pattern == null ? "" : pattern.findCode(sender, content);
            if (!code.isEmpty()) {
                return code;
            }
        }
        return "";
    }

    public static synchronized void addEmailPattern(Context context, EmailPattern pattern) {
        List<EmailPattern> patterns = new ArrayList<>();
        patterns.add(pattern);
        for (String line : load(context, PrefConst.EMAIL_PATTERNS)) {
            EmailPattern saved = EmailPattern.parse(line);
            if (saved != null && !saved.equals(pattern) && patterns.size() < MAX_EMAIL_PATTERNS) {
                patterns.add(saved);
            }
        }
        save(context, PrefConst.EMAIL_PATTERNS, patterns);
    }

    private static void remove(List<SiteProfile> sites, SiteProfile profile) {
        for (Iterator<SiteProfile> it = sites.iterator(); it.hasNext(); ) {
            if (it.next().matches(profile.packageName, profile.site)) {
                it.remove();
            }
        }
    }

    private static String[] load(Context context, String key) {
        return PreferenceUtils.getString(context, key, "").split("\n");
    }

    private static void save(Context context, String key, List<?> items) {
        PreferenceUtils.putString(context, key, TextUtils.join("\n", items));
    }
}
