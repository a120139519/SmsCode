package com.github.tianma8023.smscode.service.accessibility;

/**
 * 页面节点。用接口隔开系统的无障碍节点，使查找逻辑可以单独测试。
 */
interface PageNode {
    /** 节点的说明文字；输入框只返回提示文字，不含已输入的内容。没有则为空字符串 */
    String getLabel();

    /** 输入框已输入的内容，没有则为空字符串 */
    String getValue();

    /** 控件或网页元素的 id，没有则为空字符串 */
    String getViewId();

    /** 在页面节点树里的层级，越里面越大 */
    int getDepth();

    boolean isRadioButton();

    boolean isButton();

    boolean isEditable();

    boolean isFocused();

    /** 是否为只能输入数字的输入框，不含电话号码和密码 */
    boolean isNumeric();

    /** 最大输入长度，未知则小于等于 0 */
    int getMaxLength();
}
