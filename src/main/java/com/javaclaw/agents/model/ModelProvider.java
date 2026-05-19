package com.javaclaw.agents.model;

import com.javaclaw.agents.Message;

import java.util.List;

/**
 * 模型提供者接口
 * 
 * 所有模型提供者（如OpenAI、Anthropic、Ollama）都必须实现此接口
 */
public interface ModelProvider {

    /**
     * 获取提供者名称
     */
    String getName();

    /**
     * 获取支持的模型列表
     */
    default List<String> getSupportedModels() {
        return List.of();
    }

    /**
     * 检查是否支持指定模型
     */
    default boolean supports(String model) {
        return getSupportedModels().stream()
                .anyMatch(m -> m.equalsIgnoreCase(model));
    }

    /**
     * 聊天完成（非流式）
     * 
     * @param request 聊天请求
     * @return 聊天响应
     */
    ChatResponse chat(ChatRequest request);

    /**
     * 流式聊天
     * 
     * 子类应该重写此方法以支持流式输出
     * 
     * @param request 聊天请求
     * @param callback 流式回调
     */
    default void chatStream(ChatRequest request, StreamCallback callback) {
        try {
            ChatResponse response = chat(request);

            if (response.getContent() != null && !response.getContent().isEmpty()) {
                String content = response.getContent();
                int chunkSize = Math.max(1, content.length() / 10);

                for (int i = 0; i < content.length(); i += chunkSize) {
                    int end = Math.min(i + chunkSize, content.length());
                    callback.onChunk(content.substring(i, end));

                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            callback.onComplete(response);
        } catch (Exception e) {
            callback.onError(e);
        }
    }

    /**
     * 流式回调接口
     */
    interface StreamCallback {
        /**
         * 接收到增量文本
         */
        void onChunk(String chunk);

        /**
         * 生成完成
         */
        void onComplete(ChatResponse response);

        /**
         * 发生错误
         */
        void onError(Throwable error);
    }
}
