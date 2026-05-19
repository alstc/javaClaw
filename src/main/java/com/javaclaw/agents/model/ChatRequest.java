package com.javaclaw.agents.model;

import com.javaclaw.agents.Message;

import java.util.List;

/**
 * 聊天请求 - 统一的模型调用请求格式
 */
public class ChatRequest {
    /** 模型标识 */
    private String model;

    /** 消息列表 */
    private List<Message> messages;

    /** 温度参数 (0.0-2.0) */
    private double temperature = 0.7;

    /** 最大token */
    private int maxTokens = 4000;

    /** 是否流式输出 */
    private boolean stream = false;

    /** 停止序列 */
    private List<String> stop;

    /** 顶部概率阈值(0-1) */
    private double topP;

    /** 生成种子（用于复现） */
    private Integer seed;

    public ChatRequest() {
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public List<Message> getMessages() {
        return messages;
    }

    public void setMessages(List<Message> messages) {
        this.messages = messages;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public boolean isStream() {
        return stream;
    }

    public void setStream(boolean stream) {
        this.stream = stream;
    }

    public List<String> getStop() {
        return stop;
    }

    public void setStop(List<String> stop) {
        this.stop = stop;
    }

    public double getTopP() {
        return topP;
    }

    public void setTopP(double topP) {
        this.topP = topP;
    }

    public Integer getSeed() {
        return seed;
    }

    public void setSeed(Integer seed) {
        this.seed = seed;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private final ChatRequest request = new ChatRequest();

        public Builder model(String model) {
            request.setModel(model);
            return this;
        }

        public Builder messages(List<Message> messages) {
            request.setMessages(messages);
            return this;
        }

        public Builder temperature(double temperature) {
            request.setTemperature(temperature);
            return this;
        }

        public Builder maxTokens(int maxTokens) {
            request.setMaxTokens(maxTokens);
            return this;
        }

        public Builder stream(boolean stream) {
            request.setStream(stream);
            return this;
        }

        public Builder stop(List<String> stop) {
            request.setStop(stop);
            return this;
        }

        public Builder topP(double topP) {
            request.setTopP(topP);
            return this;
        }

        public Builder seed(Integer seed) {
            request.setSeed(seed);
            return this;
        }

        public ChatRequest build() {
            return request;
        }
    }
}