package com.javaclaw.agents.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.Message;
import com.javaclaw.agents.model.ChatRequest;
import com.javaclaw.agents.model.ChatResponse;
import com.javaclaw.agents.model.ModelProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Anthropic Claude 模型提供者
 * 
 * 支持的模型:
 * - claude-3-5-sonnet-20241022  (最新，性价比高)
 * - claude-3-opus-20240229      (最强大)
 * - claude-3-sonnet-20240229    (平衡)
 * - claude-3-haiku-20240307     (快速便宜)
 * 
 * 配置项:
 * - anthropic.api_key: API密钥
 * - anthropic.base_url: API基础URL
 */
@Component
public class AnthropicProvider implements ModelProvider {

    private static final Logger log = LoggerFactory.getLogger(AnthropicProvider.class);

    /** API密钥 */
    @Value("${anthropic.api_key:}")
    private String apiKey;

    /** API基础URL */
    @Value("${anthropic.base_url:https://api.anthropic.com}")
    private String baseUrl;

    /** REST客户端 */
    private final RestClient restClient;

    /** JSON处理器 */
    private final ObjectMapper objectMapper;

    public AnthropicProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder()
                .baseUrl("https://api.anthropic.com")
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader("anthropic-version", "2023-06-01")
                .build();
    }

    @Override
    public String getName() {
        return "anthropic";
    }

    @Override
    public List<String> getSupportedModels() {
        return List.of(
            "claude-3-5-sonnet-20241022",
            "claude-3-opus-20240229",
            "claude-3-sonnet-20240229",
            "claude-3-haiku-20240307"
        );
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        log.info("Anthropic API 调用 - 模型: {}", request.getModel());

        try {
            // 构建请求体（Anthropic格式）
            Map<String, Object> body = new HashMap<>();
            body.put("model", request.getModel());
            body.put("messages", convertMessages(request.getMessages()));
            body.put("max_tokens", request.getMaxTokens());

            if (request.getTemperature() > 0) {
                body.put("temperature", request.getTemperature());
            }

            // 发送请求
            String response = restClient.post()
                    .uri("/v1/messages")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            return parseResponse(response, request.getModel());

        } catch (Exception e) {
            log.error("Anthropic API 调用失败", e);
            return createErrorResponse(e.getMessage());
        }
    }

    /**
     * 将内部消息格式转换为Anthropic格式
     * 注意：Anthropic不支持system消息，需要特殊处理
     */
    private List<Map<String, String>> convertMessages(List<Message> messages) {
        return messages.stream()
                .filter(msg -> !msg.getRole().equals("system"))  // 系统消息单独处理
                .map(msg -> {
                    Map<String, String> map = new HashMap<>();
                    // Anthropic使用不同的角色名
                    String role = msg.getRole().equals("assistant") ? "assistant" : "user";
                    map.put("role", role);
                    map.put("content", msg.getContent());
                    return map;
                })
                .collect(Collectors.toList());
    }

    /**
     * 解析Anthropic响应
     */
    private ChatResponse parseResponse(String responseBody, String model) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);

            // 检查错误
            if (root.has("error")) {
                String error = root.get("error").get("message").asText();
                return createErrorResponse(error);
            }

            ChatResponse response = new ChatResponse();
            response.setSuccess(true);
            response.setModel(model);

            // 提取内容
            JsonNode content = root.get("content");
            if (content != null && content.isArray() && content.size() > 0) {
                response.setContent(content.get(0).get("text").asText());
            }

            response.setFinishReason(root.get("stop_reason").asText());

            // 提取使用统计
            if (root.has("usage")) {
                JsonNode usage = root.get("usage");
                ChatResponse.TokenUsage tokenUsage = new ChatResponse.TokenUsage();
                tokenUsage.setPromptTokens(usage.get("input_tokens").asInt());
                tokenUsage.setCompletionTokens(usage.get("output_tokens").asInt());
                tokenUsage.setTotalTokens(
                    usage.get("input_tokens").asInt() + usage.get("output_tokens").asInt()
                );
                response.setUsage(tokenUsage);
            }

            return response;

        } catch (Exception e) {
            log.error("解析Anthropic响应失败", e);
            return createErrorResponse("响应解析失败: " + e.getMessage());
        }
    }

    private ChatResponse createErrorResponse(String error) {
        ChatResponse response = new ChatResponse();
        response.setSuccess(false);
        response.setError(error);
        return response;
    }
}