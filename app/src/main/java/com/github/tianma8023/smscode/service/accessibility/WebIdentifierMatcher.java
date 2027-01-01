package com.github.tianma8023.smscode.service.accessibility;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 在页面节点中寻找与短信网页识别码完全相同的单选项，以及它后面的验证码输入框。
 * 任何有歧义的情况都视为不匹配。
 */
class WebIdentifierMatcher {

    interface PageNode {
        /** 节点自身的文字，没有则返回 null 或空字符串 */
        String getLabel();

        boolean isRadioButton();

        boolean isEditable();

        /** 输入框的提示文字是否含有验证码关键字 */
        boolean hasCodeHint();
    }

    static class Match<T extends PageNode> {
        final T option;
        /** 无法确定输入框时为 null */
        final T input;

        Match(T option, T input) {
            this.option = option;
            this.input = input;
        }
    }

    private static final Pattern IDENTIFIER_LIKE = Pattern.compile("[A-Za-z0-9]{3,8}");

    private WebIdentifierMatcher() {
    }

    /**
     * @param nodes 按页面顺序排列的节点
     * @return 没有唯一且完全相同的选项时返回 null
     */
    static <T extends PageNode> Match<T> match(List<T> nodes, String identifier) {
        int optionIndex = -1;
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).isRadioButton() && identifier.equals(optionLabel(nodes, i))) {
                if (optionIndex != -1) {
                    return null; // 有多个相同的选项
                }
                optionIndex = i;
            }
        }
        if (optionIndex == -1) {
            return null;
        }
        return new Match<>(nodes.get(optionIndex), findInput(nodes, optionIndex));
    }

    private static <T extends PageNode> String optionLabel(List<T> nodes, int radioIndex) {
        String own = normalize(nodes.get(radioIndex).getLabel());
        if (!own.isEmpty()) {
            return own;
        }
        // 网页没有把文字关联到单选按钮，只能取按钮后面的文字。
        // 如果第一个按钮前面就是类似识别码的文字，说明文字可能在按钮前面，无法可靠配对。
        if (isLabelBeforeRadio(nodes)) {
            return "";
        }
        for (int i = radioIndex + 1; i < nodes.size(); i++) {
            T node = nodes.get(i);
            if (node.isRadioButton() || node.isEditable()) {
                return "";
            }
            String label = normalize(node.getLabel());
            if (!label.isEmpty()) {
                return label;
            }
        }
        return "";
    }

    private static <T extends PageNode> boolean isLabelBeforeRadio(List<T> nodes) {
        String previous = "";
        for (T node : nodes) {
            if (node.isRadioButton()) {
                return IDENTIFIER_LIKE.matcher(previous).matches();
            }
            String label = normalize(node.getLabel());
            if (!label.isEmpty()) {
                previous = label;
            }
        }
        return false;
    }

    /**
     * 只考虑选项之后的输入框，这样不会误填浏览器的地址栏
     */
    private static <T extends PageNode> T findInput(List<T> nodes, int optionIndex) {
        T only = null, hinted = null;
        int count = 0, hintedCount = 0;
        for (T node : nodes.subList(optionIndex + 1, nodes.size())) {
            if (!node.isEditable()) {
                continue;
            }
            only = node;
            count++;
            if (node.hasCodeHint()) {
                hinted = node;
                hintedCount++;
            }
        }
        if (count == 1) {
            return only;
        }
        return hintedCount == 1 ? hinted : null;
    }

    private static String normalize(String text) {
        // NFKC 把全角字符和不换行空格转为普通字符
        return text == null ? "" : Normalizer.normalize(text, Normalizer.Form.NFKC).trim();
    }
}
