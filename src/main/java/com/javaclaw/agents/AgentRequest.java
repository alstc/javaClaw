package com.javaclaw.agents;

import java.util.List;

/**
 * Agent请求数据
 */
public class AgentRequest {
    /** 会话ID */
    private String sessionId;

    /** 消息ID */
    private String messageId;

    /** 通道ID */
    private String channelId;

    /** 用户ID */
    private String userId;

    /** 消息列表 */
    private List<Message> messages;

    /** 使用的模型 */
    private String model;

    /** 生成温度，控制随机性(0.0-2.0) */
    private Double temperature = 0.7;

    /** 最大生成token */
    private Integer maxTokens = 4000;

    public AgentRequest() {
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public List<Message> getMessages() {
        return messages;
    }

    public void setMessages(List<Message> messages) {
        this.messages = messages;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Double getTemperature() {
        return temperature;
    }

    public void setTemperature(Double temperature) {
        this.temperature = temperature;
    }

    public Integer getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(Integer maxTokens) {
        this.maxTokens = maxTokens;
    }
}
