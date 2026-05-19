package com.javaclaw.agents;

/**
 * Agent响应数据
 */
public class AgentResponse {
    /** 消息ID */
    private String messageId;

    /** 会话ID */
    private String sessionId;

    /** 文本内容响应 */
    private String content;

    /** 工具执行结果 */
    private ToolResult toolResult;

    /** Token使用统计 */
    private Object usage;

    /** 错误信息 */
    private String error;

    public AgentResponse() {
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public ToolResult getToolResult() {
        return toolResult;
    }

    public void setToolResult(ToolResult toolResult) {
        this.toolResult = toolResult;
    }

    public Object getUsage() {
        return usage;
    }

    public void setUsage(Object usage) {
        this.usage = usage;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }
}
