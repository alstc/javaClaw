package com.javaclaw.memory;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 默认上下文压缩器 - 基于消息数量和Token限制的压缩策略
 *
 * 压缩策略:
 * 1. 保留系统消息（如果存在）
 * 2. 保留最近的N条消息
 * 3. 中间的消息如果超过限制会被压缩成摘要
 * 4. 工具调用和结果会被优先保留或适当压缩
 *
 * 示例:
 * 原始: [sys, u1, a1, u2, a2, u3, a3, u4, a4]
 * 压缩: [sys, [summary u1-u3], u4, a4]
 */
@Component
public class DefaultContextCompressor implements ContextCompressor {

    private static final Logger log = LoggerFactory.getLogger(DefaultContextCompressor.class);

    /** 默认保留的最近消息数 */
    private static final int DEFAULT_RECENT_COUNT = 10;

    /** 最小保留token数量 */
    private static final int MIN_TOKEN_RESERVE = 2000;

    /** 原始token数量 */
    private int originalTokenCount = 0;

    /** 压缩后token数量 */
    private int compressedTokenCount = 0;

    @Override
    public CompressedContext compress(ContextMessage[] messages, int maxTokens, String model) {
        if (messages == null || messages.length == 0) {
            return new CompressedContext(messages, false);
        }

        // 计算总token数量
        int totalTokens = 0;
        for (ContextMessage msg : messages) {
            totalTokens += msg.getTokenCount();
        }
        originalTokenCount = totalTokens;

        // 如果没超过限制，不需要压缩
        if (totalTokens <= maxTokens) {
            compressedTokenCount = totalTokens;
            return new CompressedContext(messages, false);
        }

        log.info("上下文需要压缩: {} tokens -> 最大 {} tokens", totalTokens, maxTokens);

        List<ContextMessage> compressed = new ArrayList<>();
        List<ContextMessage> toSummarize = new ArrayList<>();

        // 1. 分离系统消息和对话消息
        ContextMessage systemMsg = null;
        List<ContextMessage> conversation = new ArrayList<>();

        for (ContextMessage msg : messages) {
            if ("system".equals(msg.getRole()) && msg.getType() == ContextMessage.MessageType.SYSTEM) {
                if (systemMsg == null) {
                    systemMsg = msg;
                }
            } else {
                conversation.add(msg);
            }
        }

        // 2. 添加系统消息
        if (systemMsg != null) {
            compressed.add(systemMsg);
        }

        // 3. 如果对话消息不多，直接添加
        if (conversation.size() <= DEFAULT_RECENT_COUNT) {
            compressed.addAll(conversation);
            compressedTokenCount = calculateTokens(compressed);
            return new CompressedContext(compressed.toArray(new ContextMessage[0]), true);
        }

        // 4. 分割消息：保留最近的，压缩较早的
        int recentCount = Math.min(DEFAULT_RECENT_COUNT, conversation.size() / 2 + 1);
        List<ContextMessage> recentMessages = conversation.subList(
                conversation.size() - recentCount, conversation.size());
        List<ContextMessage> olderMessages = conversation.subList(0, conversation.size() - recentCount);

        // 5. 生成摘要（简化实现：连接成一条消息）
        if (!olderMessages.isEmpty()) {
            ContextMessage summary = summarizeMessages(olderMessages);
            compressed.add(summary);
        }

        // 6. 添加最近的消息
        compressed.addAll(recentMessages);

        compressedTokenCount = calculateTokens(compressed);
        log.info("上下文压缩完成: {} tokens -> {} tokens", originalTokenCount, compressedTokenCount);

        return new CompressedContext(compressed.toArray(new ContextMessage[0]), true);
    }

    /**
     * 生成消息摘要
     */
    private ContextMessage summarizeMessages(List<ContextMessage> messages) {
        StringBuilder summary = new StringBuilder();
        summary.append("【早期对话摘要】\n");

        for (ContextMessage msg : messages) {
            String role = msg.getRole();
            String preview = truncate(msg.getContent(), 100);
            summary.append(role).append(": ").append(preview).append("\n");
        }

        return ContextMessage.summary(summary.toString());
    }

    /**
     * 截断文本
     */
    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        if (text.length() <= maxLen) return text;
        return text.substring(0, maxLen) + "...";
    }

    /**
     * 计算token总数
     */
    private int calculateTokens(List<ContextMessage> messages) {
        int total = 0;
        for (ContextMessage msg : messages) {
            total += msg.getTokenCount();
        }
        return total;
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
     * 将ContextMessage数组转换为Message列表
     */
    public List<com.javaclaw.agents.Message> toMessages(ContextMessage[] contextMessages) {
        List<com.javaclaw.agents.Message> messages = new ArrayList<>();
        for (ContextMessage cm : contextMessages) {
            com.javaclaw.agents.Message m = new com.javaclaw.agents.Message();
            m.setRole(cm.getRole());
            m.setContent(cm.getContent());
            messages.add(m);
        }
        return messages;
    }
}