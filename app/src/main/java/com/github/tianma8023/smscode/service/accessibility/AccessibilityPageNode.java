package com.github.tianma8023.smscode.service.accessibility;

import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.RadioButton;

/**
 * 把系统的无障碍节点转为 {@link PageNode}
 */
class AccessibilityPageNode implements PageNode {

    private final AccessibilityNodeInfo mNodeInfo;

    AccessibilityPageNode(AccessibilityNodeInfo nodeInfo) {
        mNodeInfo = nodeInfo;
    }

    AccessibilityNodeInfo getNodeInfo() {
        return mNodeInfo;
    }

    boolean isChecked() {
        return mNodeInfo.isChecked();
    }

    boolean isPassword() {
        return mNodeInfo.isPassword();
    }

    @Override
    public String getLabel() {
        CharSequence label = null;
        if (!mNodeInfo.isEditable()) {
            label = mNodeInfo.getText();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            label = mNodeInfo.getHintText();
        } else if (!TextUtils.isDigitsOnly(toText(mNodeInfo.getText()))) {
            // Android O 之前无法区分提示文字和输入的内容
            label = mNodeInfo.getText();
        }
        return toText(TextUtils.isEmpty(label) ? mNodeInfo.getContentDescription() : label);
    }

    @Override
    public String getValue() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return mNodeInfo.isShowingHintText() ? "" : toText(mNodeInfo.getText());
        }
        String text = toText(mNodeInfo.getText());
        return TextUtils.isDigitsOnly(text) ? text : "";
    }

    @Override
    public String getViewId() {
        // 格式为 "包名:id/名称"，网页元素则直接是它的 id
        String id = toText(mNodeInfo.getViewIdResourceName());
        return id.substring(id.lastIndexOf('/') + 1);
    }

    @Override
    public boolean isRadioButton() {
        // WebView 会把网页的单选按钮也标为 android.widget.RadioButton
        return mNodeInfo.isCheckable()
                && TextUtils.equals(RadioButton.class.getName(), mNodeInfo.getClassName());
    }

    @Override
    public boolean isButton() {
        return TextUtils.equals(Button.class.getName(), mNodeInfo.getClassName());
    }

    @Override
    public boolean isEditable() {
        return mNodeInfo.isEditable() && mNodeInfo.isEnabled();
    }

    @Override
    public boolean isFocused() {
        return mNodeInfo.isFocused();
    }

    @Override
    public boolean isNumeric() {
        return !mNodeInfo.isPassword()
                && (mNodeInfo.getInputType() & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER;
    }

    @Override
    public int getMaxLength() {
        return mNodeInfo.getMaxTextLength();
    }

    private static String toText(CharSequence text) {
        return text == null ? "" : text.toString();
    }
}
