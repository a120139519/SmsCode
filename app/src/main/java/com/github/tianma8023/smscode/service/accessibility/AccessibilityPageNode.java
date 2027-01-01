package com.github.tianma8023.smscode.service.accessibility;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.RadioButton;

import com.github.tianma8023.smscode.utils.SmsCodeUtils;

/**
 * 把系统的无障碍节点转为 {@link WebIdentifierMatcher} 使用的页面节点
 */
class AccessibilityPageNode implements WebIdentifierMatcher.PageNode {

    private final Context mContext;
    private final AccessibilityNodeInfo mNodeInfo;

    AccessibilityPageNode(Context context, AccessibilityNodeInfo nodeInfo) {
        mContext = context;
        mNodeInfo = nodeInfo;
    }

    AccessibilityNodeInfo getNodeInfo() {
        return mNodeInfo;
    }

    boolean isChecked() {
        return mNodeInfo.isChecked();
    }

    @Override
    public String getLabel() {
        CharSequence label = mNodeInfo.getText();
        if (TextUtils.isEmpty(label)) {
            label = mNodeInfo.getContentDescription();
        }
        return label == null ? null : label.toString();
    }

    @Override
    public boolean isRadioButton() {
        // WebView 会把网页的单选按钮也标为 android.widget.RadioButton
        return mNodeInfo.isCheckable()
                && TextUtils.equals(RadioButton.class.getName(), mNodeInfo.getClassName());
    }

    @Override
    public boolean isEditable() {
        return mNodeInfo.isEditable() && mNodeInfo.isEnabled();
    }

    @Override
    public boolean hasCodeHint() {
        CharSequence hint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? mNodeInfo.getHintText() : null;
        if (TextUtils.isEmpty(hint)) {
            hint = getLabel();
        }
        return !TextUtils.isEmpty(hint)
                && SmsCodeUtils.containsCodeKeywords(mContext, hint.toString());
    }
}
