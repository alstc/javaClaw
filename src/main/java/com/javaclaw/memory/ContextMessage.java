package com.javaclaw.memory;

/**
 * 上下文消息 - 用于压缩的标准化消息格式
 */
public class ContextMessage {
    /** 角色: user, assistant, system */
    private String role;

    /** 消息内容 */
    private String content;

    /** 消息创建时间戳（毫秒） */
    private long timestamp;

    /** 估算的token数 */
    private int tokenCount;

    /** 是否是关键消息（不应被压缩） */
    private boolean critical;

    /** 消息类型 */
    private MessageType type = MessageType.TEXT;

    public ContextMessage() {
    }

    public ContextMessage(String role, String content, long timestamp, int tokenCount, boolean critical, MessageType type) {
        this.role = role;
        this.content = content;
        this.timestamp = timestamp;
        this.tokenCount = tokenCount;
        this.critical = critical;
        this.type = type;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public int getTokenCount() {
        return tokenCount;
    }

    public void setTokenCount(int tokenCount) {
        this.tokenCount = tokenCount;
    }

    public boolean isCritical() {
        return critical;
    }

    public void setCritical(boolean critical) {
        this.critical = critical;
    }

    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    public enum MessageType {
        /** 普通文本消息 */
        TEXT,
        /** 工具调用请求 */
        TOOL_CALL,
        /** 工具执行结果 */
        TOOL_RESULT,
        /** 系统消息 */
        SYSTEM,
        /** 总结消息 */
        SUMMARY
    }

    /**
     * 创建上下文消息
     */
    public static ContextMessage of(String role, String content) {
        ContextMessage msg = new ContextMessage();
        msg.setRole(role);
        msg.setContent(content);
        msg.setTimestamp(System.currentTimeMillis());
        msg.setTokenCount(estimateTokens(content));
        return msg;
    }

    /**
     * 创建工具调用消息
     */
    public static ContextMessage toolCall(String toolName, String args) {
        ContextMessage msg = new ContextMessage();
        msg.setRole("assistant");
        msg.setContent("Tool Call: " + toolName + "\nArgs: " + args);
        msg.setType(MessageType.TOOL_CALL);
        msg.setTimestamp(System.currentTimeMillis());
        msg.setTokenCount(estimateTokens(msg.getContent()));
        return msg;
    }

    /**
     * 创建工具结果消息
     */
    public static ContextMessage toolResult(String result) {
        ContextMessage msg = new ContextMessage();
        msg.setRole("user");
        msg.setContent("Tool Result: " + result);
        msg.setType(MessageType.TOOL_RESULT);
        msg.setTimestamp(System.currentTimeMillis());
        msg.setTokenCount(estimateTokens(msg.getContent()));
        return msg;
    }

    /**
     * 创建总结消息
     */
    public static ContextMessage summary(String summary) {
        ContextMessage msg = new ContextMessage();
        msg.setRole("system");
        msg.setContent("[之前对话总结] " + summary);
        msg.setType(MessageType.SUMMARY);
        msg.setCritical(true);
        msg.setTimestamp(System.currentTimeMillis());
        msg.setTokenCount(estimateTokens(msg.getContent()));
        return msg;
    }

    /**
     * 估算token数（简单估算：中文字符=1token，英文约4字符=1token）
     */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int chineseChars = 0;
        int englishChars = 0;
        boolean inEnglish = false;

        for (char c : text.toCharArray()) {
            if (c >= 0x4E00 && c <= 0x9FA5) {
                chineseChars++;
                if (inEnglish) {
                    englishChars++;
                    inEnglish = false;
                }
            } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                inEnglish = true;
                englishChars++;
            } else {
                if (inEnglish) {
                    englishChars++;
                    inEnglish = false;
                }
            }
        }

        return (chineseChars * 2) + (englishChars / 4);
    }
}
