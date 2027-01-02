package com.github.tianma8023.smscode.entity;

/**
 * 一次自动填入的结果。不含验证码和短信内容。
 */
public class FillRecord {

    /** 名称会保存下来，不要更改 */
    public enum Result {
        FILLED, TYPED, CORRECTED, COPIED,
        NO_PAGE, NO_INPUT, REJECTED,
        IDENTIFIER_UNKNOWN, IDENTIFIER_NOT_FOUND, IDENTIFIER_NOT_SELECTED,
        SERVICE_OFF, EMAIL_HIDDEN, EMAIL_UNRECOGNIZED
    }

    public final long time;
    public final Result result;
    /** 没有打开验证页面时为空字符串 */
    public final String packageName;
    /** 不是浏览器，或读不到网址时为空字符串 */
    public final String site;
    public final boolean fromEmail;

    public FillRecord(long time, Result result, String packageName, String site, boolean fromEmail) {
        this.time = time;
        this.result = result;
        this.packageName = packageName;
        this.site = site;
        this.fromEmail = fromEmail;
    }

    @Override
    public String toString() {
        return time + "\t" + result.name() + "\t" + packageName + "\t" + site + "\t" + fromEmail;
    }

    /**
     * @return 格式不正确时返回 null
     */
    public static FillRecord parse(String line) {
        String[] parts = line.split("\t", -1);
        try {
            return new FillRecord(Long.parseLong(parts[0]), Result.valueOf(parts[1]), parts[2], parts[3],
                    Boolean.parseBoolean(parts[4]));
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            return null;
        }
    }
}
