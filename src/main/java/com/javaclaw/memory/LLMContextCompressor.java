package com.javaclaw.memory;

import com.javaclaw.agents.Message;
import com.javaclaw.agents.model.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于LLM的智能上下文压缩器
 *
 * 功能:
 * 1. 使用LLM生成对话摘要
 * 2. 保留关键信息和工具调用结果
 * 3. 更智能的压缩策略
 *
 * 压缩流程:
 * 1. 分析对话内容，识别关键信息点
 * 2. 使用LLM生成简洁摘要
 * 3. 保留系统消息和关键工具调用
 * 4. 返回压缩后的上下文
 */
@Component
public class LLMContextCompressor implements ContextCompressor {

    private static final Logger log = LoggerFactory.getLogger(LLMContextCompressor.class);

    /** 默认压缩器（当LLM不可用时回退） */
    private final DefaultContextCompressor defaultCompressor;

    /** 模型调用器 */
    private volatile ModelCaller modelCaller;

    /** 原始token数量 */
    private int originalTokenCount = 0;

    /** 压缩后token数量 */
    private int compressedTokenCount = 0;

    /**
     * 最大摘要token数量
     */
    private static final int MAX_SUMMARY_TOKENS = 500;

    public LLMContextCompressor(DefaultContextCompressor defaultCompressor) {
        this.defaultCompressor = defaultCompressor;
    }

    @Override
    public CompressedContext compress(ContextMessage[] messages, int maxTokens, String model) {
        if (messages == null || messages.length == 0) {
            return new CompressedContext(messages, false);
        }

        // 计算总token数量
        originalTokenCount = calculateTotalTokens(messages);

        // 如果没超过限制，不需要压缩
        if (originalTokenCount <= maxTokens) {
            compressedTokenCount = originalTokenCount;
            return new CompressedContext(messages, false);
        }

        // 检查是否有模型调用器
        if (modelCaller == null) {
            log.warn("LLM模型调用器未设置，使用默认压缩器");
            return defaultCompressor.compress(messages, maxTokens, model);
        }

        log.info("使用LLM压缩上下文 {} tokens -> 最大 {} tokens", originalTokenCount, maxTokens);

        try {
            return compressWithLLM(messages, maxTokens, model);
        } catch (Exception e) {
            log.error("LLM压缩失败，使用默认压缩器", e);
            return defaultCompressor.compress(messages, maxTokens, model);
        }
    }

    /**
     * 使用LLM进行压缩
     */
    private CompressedContext compressWithLLM(ContextMessage[] messages, int maxTokens, String model) {
        // 1. 分析对话，分离关键信息
        List<ContextMessage> systemMessages = new ArrayList<>();
        List<ContextMessage> criticalMessages = new ArrayList<>();
        List<ContextMessage> regularMessages = new ArrayList<>();

        for (ContextMessage msg : messages) {
            if (msg.isCritical() || msg.getType() == ContextMessage.MessageType.SUMMARY) {
                criticalMessages.add(msg);
            } else if ("system".equals(msg.getRole())) {
                systemMessages.add(msg);
            } else {
                regularMessages.add(msg);
            }
        }

        // 2. 计算需要保留的token预算
        int reservedTokens = calculateTotalTokens(systemMessages) +
                           calculateTotalTokens(criticalMessages);
        int availableTokens = maxTokens - reservedTokens - MAX_SUMMARY_TOKENS;

        if (availableTokens <= 0) {
            // 空间不足，只保留系统消息和critical消息
            List<ContextMessage> result = new ArrayList<>(systemMessages);
            result.addAll(criticalMessages);
            compressedTokenCount = calculateTotalTokens(result);
            return new CompressedContext(result.toArray(new ContextMessage[0]), true);
        }

        // 3. 如果常规消息不多，直接返回
        if (calculateTotalTokens(regularMessages) <= availableTokens) {
            List<ContextMessage> result = new ArrayList<>(systemMessages);
            result.addAll(regularMessages);
            result.addAll(criticalMessages);
            compressedTokenCount = calculateTotalTokens(result);
            return new CompressedContext(result.toArray(new ContextMessage[0]), true);
        }

        // 4. 生成摘要
        ContextMessage summary = generateSummary(regularMessages, model);
        int summaryTokens = summary.getTokenCount();

        // 5. 构建最终上下文
        List<ContextMessage> result = new ArrayList<>(systemMessages);
        result.add(summary);

        // 6. 尽可能添加更多最近的消息
        int usedTokens = calculateTotalTokens(result);
        int remainingTokens = availableTokens - summaryTokens;

        if (remainingTokens > 0) {
            // 从最近的消息开始添加，直到用完预算
            for (int i = regularMessages.size() - 1; i >= 0 && usedTokens < maxTokens - 200; i--) {
                ContextMessage msg = regularMessages.get(i);
                if (usedTokens + msg.getTokenCount() <= maxTokens) {
                    result.add(result.size() - 1, msg); // 在summary之前插入
                    usedTokens += msg.getTokenCount();
                }
            }
        }

        result.addAll(criticalMessages);
        compressedTokenCount = calculateTotalTokens(result);

        log.info("LLM压缩完成: {} tokens -> {} tokens", originalTokenCount, compressedTokenCount);

        return new CompressedContext(result.toArray(new ContextMessage[0]), true);
    }

    /**
     * 使用LLM生成摘要
     */
    private ContextMessage generateSummary(List<ContextMessage> messages, String model) {
        if (messages.isEmpty()) {
            return ContextMessage.summary("（无早期对话）");
        }

        // 构建摘要提示
        StringBuilder prompt = new StringBuilder();
        prompt.append("请简洁地总结以下对话的关键信息：\n\n");

        for (ContextMessage msg : messages) {
            prompt.append(msg.getRole().toUpperCase()).append(": ");
            prompt.append(msg.getContent()).append("\n\n");
        }

        prompt.append("\n请用简洁的语言总结（不超过200字）");

        try {
            // 调用LLM生成摘要
            List<Message> summaryMessages = List.of(
                new Message() {{ setRole("user"); setContent(prompt.toString()); }}
            );

            ChatResponse response = modelCaller.call(summaryMessages);

            if (response.isSuccess() && response.getContent() != null) {
                String summary = response.getContent()
                        .replace("总结：", "")
                        .replace("Summary:", "")
                        .trim();
                return ContextMessage.summary(summary);
            }
        } catch (Exception e) {
            log.error("LLM摘要生成失败", e);
        }

        // 回退到简单摘要
        return simpleSummary(messages);
    }

    /**
     * 简单摘要（当LLM不可用时使用）
     */
    private ContextMessage simpleSummary(List<ContextMessage> messages) {
        StringBuilder sb = new StringBuilder();
        sb.append("【早期对话摘要】共").append(messages.size()).append("条消息：\n");

        int userCount = 0;
        int assistantCount = 0;

        for (ContextMessage msg : messages) {
            if ("user".equals(msg.getRole())) userCount++;
            else if ("assistant".equals(msg.getRole())) assistantCount++;
        }

        sb.append("- 用户提问 ").append(userCount).append(" 次\n");
        sb.append("- 助手回复 ").append(assistantCount).append(" 次\n");

        // 添加首尾消息预览
        if (!messages.isEmpty()) {
            sb.append("- 首条: ").append(truncate(messages.get(0).getContent(), 50)).append("\n");
            sb.append("- 末条: ").append(truncate(messages.get(messages.size()-1).getContent(), 50));
        }

        return ContextMessage.summary(sb.toString());
    }

    /**
     * 截断文本
     */
    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) return text;
        return text.substring(0, maxLen) + "...";
    }

    /**
     * 计算总token数量
     */
    private int calculateTotalTokens(List<ContextMessage> messages) {
        int total = 0;
        for (ContextMessage msg : messages) {
            total += msg.getTokenCount();
        }
        return total;
    }

    private int calculateTotalTokens(ContextMessage[] messages) {
        return calculateTotalTokens(java.util.Arrays.asList(messages));
    }

    @Override
    public int getOriginalTokenCount() {
        return originalTokenCount;
    }

    @Override
    public int getCompressedTokenCount() {
        return compressedTokenCount;
    }

    /**
     * 设置模型调用器
     */
    public void setModelCaller(ModelCaller modelCaller) {
        this.modelCaller = modelCaller;
    }

    /**
     * 模型调用器接口
     */
    @FunctionalInterface
    public interface ModelCaller {
        ChatResponse call(List<Message> messages);
    }
}