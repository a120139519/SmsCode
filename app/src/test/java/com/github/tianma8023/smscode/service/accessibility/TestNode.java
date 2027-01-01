package com.github.tianma8023.smscode.service.accessibility;

class TestNode implements PageNode {

    private final String type;
    private final String label;
    private String value = "";
    private String viewId = "";
    private boolean focused;
    private boolean numeric;
    private int maxLength = -1;
    private int depth;

    private TestNode(String type, String label) {
        this.type = type;
        this.label = label;
    }

    static TestNode radio(String label) {
        return new TestNode("radio", label);
    }

    static TestNode text(String label) {
        return new TestNode("text", label);
    }

    static TestNode button(String label) {
        return new TestNode("button", label);
    }

    static TestNode input() {
        return input("");
    }

    static TestNode input(String hint) {
        return new TestNode("input", hint);
    }

    TestNode value(String value) {
        this.value = value;
        return this;
    }

    TestNode id(String viewId) {
        this.viewId = viewId;
        return this;
    }

    TestNode focused() {
        this.focused = true;
        return this;
    }

    TestNode numeric() {
        this.numeric = true;
        return this;
    }

    TestNode depth(int depth) {
        this.depth = depth;
        return this;
    }

    TestNode max(int maxLength) {
        this.maxLength = maxLength;
        return this;
    }

    @Override
    public String getLabel() {
        return label;
    }

    @Override
    public String getValue() {
        return value;
    }

    @Override
    public String getViewId() {
        return viewId;
    }

    @Override
    public int getDepth() {
        return depth;
    }

    @Override
    public boolean isRadioButton() {
        return "radio".equals(type);
    }

    @Override
    public boolean isButton() {
        return "button".equals(type);
    }

    @Override
    public boolean isEditable() {
        return "input".equals(type);
    }

    @Override
    public boolean isFocused() {
        return focused;
    }

    @Override
    public boolean isNumeric() {
        return numeric;
    }

    @Override
    public int getMaxLength() {
        return maxLength;
    }
}
