package com.github.tianma8023.smscode.service.accessibility;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Set;

/**
 * 判断页面上的输入框是否是用户以前指明过的。
 * 只保存特征的摘要，不保存页面内容，更不含验证码。
 */
class InputMemory {

    private final Set<String> mSaved;
    private final Set<String> mAvoided;
    private final String mPackageName;
    private final String mSite;

    /**
     * @param saved   已记住的特征
     * @param avoided 填错过的输入框的特征
     * @param site  浏览器地址栏上的网站，不是浏览器则为空字符串
     */
    InputMemory(Set<String> saved, Set<String> avoided, String packageName, String site) {
        mSaved = saved;
        mAvoided = avoided;
        mPackageName = packageName;
        mSite = site;
    }

    <T extends PageNode> boolean contains(List<T> nodes, T input) {
        return !mSaved.isEmpty() && mSaved.contains(getKey(nodes, input));
    }

    <T extends PageNode> boolean isAvoided(List<T> nodes, T input) {
        return !mAvoided.isEmpty() && mAvoided.contains(getKey(nodes, input));
    }

    /**
     * 应用、网站、输入框的 id 和文字都相同，才视为同一个输入框
     */
    <T extends PageNode> String getKey(List<T> nodes, T input) {
        String label = CodeInputFinder.labelBefore(nodes, input);
        StringBuilder key = new StringBuilder();
        append(key, mPackageName);
        append(key, mSite);
        // 有些网页每次载入时，id 里的编号都不同，例如 mat-input-3、:r1:
        append(key, input.getLabel().isEmpty() && label.isEmpty() ? input.getViewId()
                : normalize(input.getViewId().replaceAll(":\\w+:", "")));
        append(key, normalize(input.getLabel()));
        append(key, normalize(label));
        if (input.getViewId().isEmpty() && input.getLabel().isEmpty() && label.isEmpty()) {
            // 输入框没有任何文字，改用它的位置和整页文字来辨认
            List<T> inputs = CodeInputFinder.editableNodes(nodes);
            append(key, inputs.indexOf(input) + "/" + inputs.size());
            for (T node : nodes) {
                if (!node.isEditable()) {
                    append(key, normalize(node.getLabel()));
                }
            }
        }
        return digest(key.toString());
    }

    /** 去掉倒数秒数、手机号等每次都不同的数字 */
    private static String normalize(String text) {
        return text.replaceAll("[0-9*\\s]+", "");
    }

    private static void append(StringBuilder key, String text) {
        key.append(text).append('\n');
    }

    private static String digest(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(Charset.forName("UTF-8")));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
