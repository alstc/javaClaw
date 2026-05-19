package com.javaclaw.agents.model;

import java.util.List;

/**
 * 模型配置
 */
public class ModelConfig {
    private double temperature = 0.7;
    private int maxTokens = 4000;
    private double topP = 1.0;
    private List<String> stop;

    public ModelConfig() {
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

    public double getTopP() {
        return topP;
    }

    public void setTopP(double topP) {
        this.topP = topP;
    }

    public List<String> getStop() {
        return stop;
    }

    public void setStop(List<String> stop) {
        this.stop = stop;
    }

    public static ModelConfig defaultConfig() {
        return new ModelConfig();
    }

    public static ModelConfig creative() {
        ModelConfig config = new ModelConfig();
        config.setTemperature(0.9);
        return config;
    }

    public static ModelConfig precise() {
        ModelConfig config = new ModelConfig();
        config.setTemperature(0.3);
        return config;
    }
}