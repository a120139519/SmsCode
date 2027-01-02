package com.github.tianma8023.smscode.entity;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 在某个网站或应用上要怎么填，以及学到的输入框
 */
public class SiteProfile {

    /** 名称会保存下来，不要更改 */
    public enum Action {
        /** 自动寻找输入框 */
        AUTO,
        /** 只填用户点选的输入框 */
        FOCUSED,
        /** 不填入，只复制 */
        COPY
    }

    private static final int MAX_INPUTS = 10;

    public final String packageName;
    public final String site;
    public Action action = Action.AUTO;
    public long lastTime;

    /** 用户指明过的输入框，以及填错过的输入框，都只是特征的摘要 */
    private final Set<String> mLearned = new LinkedHashSet<>();
    private final Set<String> mAvoided = new LinkedHashSet<>();

    public SiteProfile(String packageName, String site) {
        this.packageName = packageName;
        this.site = site;
    }

    public boolean matches(String packageName, String site) {
        return this.packageName.equals(packageName) && this.site.equals(site);
    }

    public Set<String> getLearned() {
        return mLearned;
    }

    public Set<String> getAvoided() {
        return mAvoided;
    }

    public void learn(String input) {
        mAvoided.remove(input);
        add(mLearned, input);
    }

    public void avoid(String input) {
        mLearned.remove(input);
        add(mAvoided, input);
    }

    private static void add(Set<String> inputs, String input) {
        inputs.remove(input);
        inputs.add(input);
        if (inputs.size() > MAX_INPUTS) {
            inputs.remove(inputs.iterator().next());
        }
    }

    @Override
    public String toString() {
        return packageName + "\t" + site + "\t" + action.name() + "\t" + lastTime
                + "\t" + join(mLearned) + "\t" + join(mAvoided);
    }

    /**
     * @return 格式不正确时返回 null
     */
    public static SiteProfile parse(String line) {
        String[] parts = line.split("\t", -1);
        try {
            SiteProfile profile = new SiteProfile(parts[0], parts[1]);
            profile.action = Action.valueOf(parts[2]);
            profile.lastTime = Long.parseLong(parts[3]);
            split(parts[4], profile.mLearned);
            split(parts[5], profile.mAvoided);
            return profile;
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            return null;
        }
    }

    private static String join(Set<String> inputs) {
        StringBuilder sb = new StringBuilder();
        for (String input : inputs) {
            sb.append(sb.length() == 0 ? "" : ",").append(input);
        }
        return sb.toString();
    }

    private static void split(String text, Set<String> inputs) {
        if (!text.isEmpty()) {
            inputs.addAll(Arrays.asList(text.split(",")));
        }
    }
}
