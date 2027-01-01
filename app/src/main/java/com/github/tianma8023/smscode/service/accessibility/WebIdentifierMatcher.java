package com.github.tianma8023.smscode.service.accessibility;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 在页面节点中寻找与短信网页识别码完全相同的单选项。
 * 任何有歧义的情况都视为不匹配。
 */
class WebIdentifierMatcher {

    static class Match<T extends PageNode> {
        final T option;
        /** 选项之后的节点。验证码只填在选项之后，不会误填浏览器的地址栏 */
        final List<T> nodesAfterOption;

        Match(T option, List<T> nodesAfterOption) {
            this.option = option;
            this.nodesAfterOption = nodesAfterOption;
        }
    }

    private static final Pattern IDENTIFIER_LIKE = Pattern.compile("[A-Za-z0-9]{2,12}");

    private static final Pattern CODE_LIKE = Pattern.compile("[A-Z0-9]{2,12}");
    private static final Pattern PAGE_SIGN = Pattern.compile(
            "(?:識別|识别|辨識|辨识|核對|核对|驗證|验证|認證|认证)|identif|verif", Pattern.CASE_INSENSITIVE);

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
        return new Match<>(nodes.get(optionIndex), nodes.subList(optionIndex + 1, nodes.size()));
    }

    /**
     * 页面上有没有可能是识别码的选项。只有单选按钮时，也可能是无关的设置页面，所以还要有其他迹象。
     */
    static <T extends PageNode> boolean hasOptions(List<T> nodes) {
        boolean hasRadio = false;
        boolean hasSign = false;
        for (int i = 0; i < nodes.size(); i++) {
            T node = nodes.get(i);
            hasRadio |= node.isRadioButton();
            hasSign |= node.isEditable() || PAGE_SIGN.matcher(node.getLabel()).find()
                    || node.isRadioButton() && CODE_LIKE.matcher(optionLabel(nodes, i)).matches();
        }
        return hasRadio && hasSign;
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

    private static String normalize(String text) {
        // NFKC 把全角字符和不换行空格转为普通字符
        return Normalizer.normalize(text, Normalizer.Form.NFKC).trim();
    }
}
