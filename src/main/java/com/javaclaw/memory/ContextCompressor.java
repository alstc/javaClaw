package com.javaclaw.memory;

/**
 * 上下文压缩接口
 *
 * 定义上下文压缩的行为，用于管理对话历史的长度
 */
public interface ContextCompressor {

    /**
     * 压缩上下文消息
     *
     * @param messages 原始消息列表
     * @param maxTokens 最大token限制
     * @param model 模型标识符
     * @return 压缩后的消息列表
     */
    CompressedContext compress(ContextMessage[] messages, int maxTokens, String model);

    /**
     * 获取压缩前的token数
     */
    int getOriginalTokenCount();

    /**
     * 获取压缩后的token数
     */
    int getCompressedTokenCount();

    /**
     * 压缩后的上下文
     */
    record CompressedContext(ContextMessage[] messages, boolean wasCompressed) {}
}
