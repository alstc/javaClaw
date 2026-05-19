package com.javaclaw.agents;

/**
 * 工具结果数据
 */
public class ToolResult {
    /** 工具名称 */
    private String toolName;

    /** 是否成功 */
    private boolean success;

    /** 执行结果 */
    private Object result;

    /** 错误信息 */
    private String error;

    public ToolResult() {
    }

    public String getToolName() {
        return toolName;
    }

    public void setToolName(String toolName) {
        this.toolName = toolName;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public Object getResult() {
        return result;
    }

    public void setResult(Object result) {
        this.result = result;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public static ToolResult success(String toolName, Object result) {
        ToolResult tr = new ToolResult();
        tr.setToolName(toolName);
        tr.setSuccess(true);
        tr.setResult(result);
        return tr;
    }

    public static ToolResult error(String error) {
        ToolResult tr = new ToolResult();
        tr.setSuccess(false);
        tr.setError(error);
        return tr;
    }
}