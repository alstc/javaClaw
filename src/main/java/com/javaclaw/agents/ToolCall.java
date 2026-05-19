package com.javaclaw.agents;

/**
 * 工具调用数据
 */
public class ToolCall {
    /** 工具名称 */
    private String toolName;

    /** 工具参数 */
    private Object arguments;

    public ToolCall() {
    }

    public String getToolName() {
        return toolName;
    }

    public void setToolName(String toolName) {
        this.toolName = toolName;
    }

    public Object getArguments() {
        return arguments;
    }

    public void setArguments(Object arguments) {
        this.arguments = arguments;
    }
}