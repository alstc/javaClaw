package com.javaclaw.memory;

import com.javaclaw.agents.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

/**
 * 上下文管理器 - 管理对话历史的压缩和检索
 *
 * 功能:
 * 1. 维护对话历史
 * 2. 自动触发上下文压缩
 * 3. 支持多种压缩策略
 * 4. 提供上下文检索功能
 *
 * 使用方式:
 * 1. 通过addMessage()添加消息
 * 2. 通过getContext()获取压缩后的上下文
 * 3. 管理员可以手动触发压缩
 */
@Component
public class ContextManager {

    private static final Logger log = LoggerFactory.getLogger(ContextManager.class);

    /** 上下文压缩器 */
    private final ContextCompressor compressor;

    /** LLM压缩器（可选） */
    private final LLMContextCompressor llmCompressor;

    /** 最大token数 */
    @Value("${context.max_tokens:6000}")
    private int maxTokens;

    /** 警告阈值 */
    @Value("${context.warning_threshold:5000}")
    private int warningThreshold;

    /** 压缩阈值 */
    @Value("${context.compress_threshold:5500}")
    private int compressThreshold;

    /** 最大保留消息数 */
    @Value("${context.max_messages:1000}")
    private int maxMessages;

    /** 上下文历史 */
    private final LinkedList<ContextMessage> history = new LinkedList<>();

    /** 当前token数估算 */
    private int currentTokens = 0;

    /** 是否已压缩过 */
    private boolean hasCompressed = false;

    /** 压缩次数统计 */
    private int compressCount = 0;

    public ContextManager(DefaultContextCompressor defaultCompressor,
                         LLMContextCompressor llmCompressor) {
        this.compressor = defaultCompressor;
        this.llmCompressor = llmCompressor;
    }

    /**
     * 添加消息到上下文
     */
    public void addMessage(String role, String content) {
        ContextMessage msg = ContextMessage.of(role, content);
        addMessage(msg);
    }

    /**
     * 添加上下文消息
     */
    public void addMessage(ContextMessage msg) {
        history.addLast(msg);
        currentTokens += msg.getTokenCount();

        if (history.size() > maxMessages) {
            ContextMessage removed = history.removeFirst();
            currentTokens -= removed.getTokenCount();
            log.debug("移除早期消息，释放空间");
        }

        if (currentTokens >= compressThreshold) {
            log.info("上下文达到压缩阈值 ({} tokens)，触发自动压缩", currentTokens);
            compress();
        } else if (currentTokens >= warningThreshold) {
            log.warn("上下文token数较高: {} / {}", currentTokens, maxTokens);
        }
    }

    /**
     * 添加工具调用消息
     */
    public void addToolCall(String toolName, String args) {
        ContextMessage msg = ContextMessage.toolCall(toolName, args);
        msg.setCritical(true);
        addMessage(msg);
    }

    /**
     * 添加工具结果消息
     */
    public void addToolResult(String result) {
        ContextMessage msg = ContextMessage.toolResult(result);
        addMessage(msg);
    }

    /**
     * 获取压缩后的上下文
     */
    public List<Message> getContext() {
        return getContext(maxTokens);
    }

    /**
     * 获取压缩后的上下文
     */
    public List<Message> getContext(int tokenLimit) {
        ContextMessage[] messages = history.toArray(new ContextMessage[0]);

        ContextCompressor.CompressedContext compressed;
        if (llmCompressor != null && llmCompressor.getCompressedTokenCount() == 0) {
            compressed = llmCompressor.compress(messages, tokenLimit, "default");
        } else {
            compressed = compressor.compress(messages, tokenLimit, "default");
        }

        return toMessages(compressed.messages());
    }

    /**
     * 手动触发压缩
     */
    public CompressionResult compress(boolean useLLM) {
        if (history.isEmpty()) {
            return new CompressionResult(0, 0, 0);
        }

        ContextMessage[] messages = history.toArray(new ContextMessage[0]);
        int beforeTokens = compressor.getOriginalTokenCount();

        ContextCompressor.CompressedContext compressed;
        if (useLLM && llmCompressor != null) {
            compressed = llmCompressor.compress(messages, maxTokens, "default");
        } else {
            compressed = compressor.compress(messages, maxTokens, "default");
        }

        int afterTokens = compressor.getCompressedTokenCount();

        if (compressed.wasCompressed()) {
            history.clear();
            for (ContextMessage msg : compressed.messages()) {
                history.add(msg);
            }
            currentTokens = afterTokens;
            hasCompressed = true;
            compressCount++;
        }

        log.info("压缩完成: {} tokens -> {} tokens (减少 {}%)",
                beforeTokens, afterTokens,
                (beforeTokens - afterTokens) * 100 / beforeTokens);

        return new CompressionResult(beforeTokens, afterTokens, compressCount);
    }

    /**
     * 使用默认策略压缩
     */
    public CompressionResult compress() {
        return compress(false);
    }

    public int getCurrentTokens() {
        return currentTokens;
    }

    public int getMessageCount() {
        return history.size();
    }

    public boolean hasCompressed() {
        return hasCompressed;
    }

    public int getCompressCount() {
        return compressCount;
    }

    /**
     * 清空上下文
     */
    public void clear() {
        history.clear();
        currentTokens = 0;
        hasCompressed = false;
        log.info("上下文已清空");
    }

    /**
     * 获取原始上下文（不压缩）
     */
    public List<Message> getRawContext() {
        return toMessages(history.toArray(new ContextMessage[0]));
    }

    /**
     * 获取统计信息
     */
    public Stats getStats() {
        return new Stats(
                history.size(),
                currentTokens,
                maxTokens,
                hasCompressed,
                compressCount,
                (currentTokens * 100) / maxTokens
        );
    }

    /**
     * 将ContextMessage数组转换为Message列表
     */
    private List<Message> toMessages(ContextMessage[] contextMessages) {
        List<Message> messages = new ArrayList<>();
        for (ContextMessage cm : contextMessages) {
            Message m = new Message();
            m.setRole(cm.getRole());
            m.setContent(cm.getContent());
            messages.add(m);
        }
        return messages;
    }

    public static class CompressionResult {
        private final int beforeTokens;
        private final int afterTokens;
        private final int compressCount;

        public CompressionResult(int beforeTokens, int afterTokens, int compressCount) {
            this.beforeTokens = beforeTokens;
            this.afterTokens = afterTokens;
            this.compressCount = compressCount;
        }

        public int getBeforeTokens() {
            return beforeTokens;
        }

        public int getAfterTokens() {
            return afterTokens;
        }

        public int getCompressCount() {
            return compressCount;
        }

        public int getSavedTokens() {
            return beforeTokens - afterTokens;
        }

        public double getCompressionRatio() {
            if (beforeTokens == 0) return 0;
            return (beforeTokens - afterTokens) * 100.0 / beforeTokens;
        }
    }

    public static class Stats {
        private final int messageCount;
        private final int currentTokens;
        private final int maxTokens;
        private final boolean hasCompressed;
        private final int compressCount;
        private final int usagePercent;

        public Stats(int messageCount, int currentTokens, int maxTokens,
                     boolean hasCompressed, int compressCount, int usagePercent) {
            this.messageCount = messageCount;
            this.currentTokens = currentTokens;
            this.maxTokens = maxTokens;
            this.hasCompressed = hasCompressed;
            this.compressCount = compressCount;
            this.usagePercent = usagePercent;
        }

        public int getMessageCount() {
            return messageCount;
        }

        public int getCurrentTokens() {
            return currentTokens;
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public boolean isHasCompressed() {
            return hasCompressed;
        }

        public int getCompressCount() {
            return compressCount;
        }

        public int getUsagePercent() {
            return usagePercent;
        }
    }
}