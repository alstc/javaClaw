package com.javaclaw.agents.model;

/**
 * 聊天响应 - 统一的模型调用响应格式
 */
public class ChatResponse {
    /** 响应内容 */
    private String content;

    /** 使用的模型 */
    private String model;

    /** 完成原因 */
    private String finishReason;

    /** token使用统计 */
    private TokenUsage usage;

    /** 错误信息 */
    private String error;

    /** 是否成功 */
    private boolean success = true;

    public ChatResponse() {
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getFinishReason() {
        return finishReason;
    }

    public void setFinishReason(String finishReason) {
        this.finishReason = finishReason;
    }

    public TokenUsage getUsage() {
        return usage;
    }

    public void setUsage(TokenUsage usage) {
        this.usage = usage;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public static class TokenUsage {
        /** 输入token */
        private int promptTokens;
        /** 输出token */
        private int completionTokens;
        /** 总token */
        private int totalTokens;

        public TokenUsage() {
        }

        public int getPromptTokens() {
            return promptTokens;
        }

        public void setPromptTokens(int promptTokens) {
            this.promptTokens = promptTokens;
        }

        public int getCompletionTokens() {
            return completionTokens;
        }

        public void setCompletionTokens(int completionTokens) {
            this.completionTokens = completionTokens;
        }

        public int getTotalTokens() {
            return totalTokens;
        }

        public void setTotalTokens(int totalTokens) {
            this.totalTokens = totalTokens;
        }
    }
}