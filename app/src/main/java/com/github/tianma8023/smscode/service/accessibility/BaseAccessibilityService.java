package com.github.tianma8023.smscode.service.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public abstract class BaseAccessibilityService extends AccessibilityService {

    /**
     * 模拟输入
     *
     * @param nodeInfo nodeInfo
     * @param text text
     * @return 系统是否接受了输入操作
     */
    public boolean inputText(AccessibilityNodeInfo nodeInfo, CharSequence text) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return nodeInfo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {

    }

    @Override
    public void onInterrupt() {

    }
}
