package com.javaclaw.agents;

import com.javaclaw.agents.model.*;
import com.javaclaw.agents.provider.AnthropicProvider;
import com.javaclaw.agents.provider.OllamaProvider;
import com.javaclaw.agents.provider.OpenAiProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模型路由器 - 统一的模型调用入口
 * 
 * 功能说明:
 * 1. 自动识别模型类型并路由到对应的提供者
 * 2. 支持多模型并发调用
 * 3. 提供模型列表和状态查询
 * 4. 支持流式输出
 * 
 * 支持的模型前缀:
 * - openai/*      -> OpenAI API (GPT-4, GPT-3.5)
 * - anthropic/*   -> Anthropic API (Claude-3, Claude-2)
 * - ollama/*      -> Ollama 本地模型
 * - localai/*     -> LocalAI 本地模型
 * - 其它          -> 默认提供者
 */
@Component
public class ModelRouter {

    private static final Logger log = LoggerFactory.getLogger(ModelRouter.class);

    /** 模型提供者注册表 */
    private final Map<String, ModelProvider> providers = new ConcurrentHashMap<>();

    /** 默认提供者 */
    private ModelProvider defaultProvider;

    /**
     * 构造函数 - 自动注册内置提供者
     */
    public ModelRouter(
            OpenAiProvider openAiProvider,
            AnthropicProvider anthropicProvider,
            OllamaProvider ollamaProvider) {

        // 注册提供者
        registerProvider("openai", openAiProvider);
        registerProvider("anthropic", anthropicProvider);
        registerProvider("ollama", ollamaProvider);

        // 设置默认提供者
        defaultProvider = openAiProvider;
    }

    /**
     * 注册模型提供者
     * 
     * @param name 提供者名称
     * @param provider 提供者实例
     */
    public void registerProvider(String name, ModelProvider provider) {
        providers.put(name.toLowerCase(), provider);
        log.info("已注册模型提供者: {}", name);
    }

    /**
     * 调用模型
     * 
     * @param model 模型标识符，格式: provider/model-name
     *               例如: openai/gpt-4, anthropic/claude-3-opus
     * @param messages 消息列表
     * @return 模型响应
     */
    public ChatResponse callModel(String model, List<Message> messages) {
        return callModel(model, messages, ModelConfig.defaultConfig());
    }

    /**
     * 调用模型（带配置参数）
     * 
     * @param model 模型标识
     * @param messages 消息列表
     * @param config 模型配置
     * @return 模型响应
     */
    public ChatResponse callModel(String model, List<Message> messages, ModelConfig config) {
        log.info("调用模型: {} with {} 条消息", model, messages.size());

        // 解析模型前缀
        String[] parts = model.split("/", 2);
        String providerName = parts.length > 1 ? parts[0] : "default";
        String modelName = parts.length > 1 ? parts[1] : model;

        // 获取对应的提供者
        ModelProvider provider = providers.get(providerName.toLowerCase());
        if (provider == null) {
            log.warn("未找到提供者: {}，使用默认提供者", providerName);
            provider = defaultProvider;
        }

        // 构建请求
        ChatRequest request = ChatRequest.builder()
                .model(modelName)
                .messages(messages)
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .stream(false)
                .build();

        try {
            return provider.chat(request);
        } catch (Exception e) {
            log.error("模型调用失败: {}", model, e);
            ChatResponse error = new ChatResponse();
            error.setSuccess(false);
            error.setError(e.getMessage());
            return error;
        }
    }

    /**
     * 流式调用模型
     * 
     * @param request 聊天请求
     * @param onChunk 增量文本回调
     * @param onComplete 完成回调
     * @param onError 错误回调
     */
    public void chatStream(
            ChatRequest request,
            java.util.function.Consumer<String> onChunk,
            java.util.function.Consumer<ChatResponse> onComplete,
            java.util.function.Consumer<Throwable> onError) {

        String model = request.getModel();
        log.info("流式调用模型: {}", model);

        // 解析模型前缀
        String[] parts = model.split("/", 2);
        String providerName = parts.length > 1 ? parts[0] : "default";
        String modelName = parts.length > 1 ? parts[1] : model;

        // 获取对应的提供者
        ModelProvider provider = providers.get(providerName.toLowerCase());
        if (provider == null) {
            log.warn("未找到提供者: {}，使用默认提供者", providerName);
            provider = defaultProvider;
        }

        // 更新请求中的模型名称
        request.setModel(modelName);
        request.setStream(true);

        try {
            // 使用提供商的流式方法
            provider.chatStream(request, new ModelProvider.StreamCallback() {
                private final StringBuilder fullContent = new StringBuilder();

                @Override
                public void onChunk(String chunk) {
                    fullContent.append(chunk);
                    onChunk.accept(chunk);
                }

                @Override
                public void onComplete(ChatResponse response) {
                    // 确保content被设置
                    if (response.getContent() == null && fullContent.length() > 0) {
                        response.setContent(fullContent.toString());
                    }
                    onComplete.accept(response);
                }

                @Override
                public void onError(Throwable error) {
                    onError.accept(error);
                }
            });
        } catch (Exception e) {
            log.error("流式调用失败: {}", model, e);
            onError.accept(e);
        }
    }

    /**
     * 获取所有已注册的提供者
     */
    public Map<String, ModelProvider> getProviders() {
        return providers;
    }
}