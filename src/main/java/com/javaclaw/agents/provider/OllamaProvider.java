package com.javaclaw.agents.provider;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.Message;
import com.javaclaw.agents.model.ChatRequest;
import com.javaclaw.agents.model.ChatResponse;
import com.javaclaw.agents.model.ModelProvider;

/**
 * Ollama 本地模型提供者
 *
 * Ollama允许在本地运行开源LLM模型
 * 下载地址: https://ollama.ai
 *
 * 支持的模型:
 * - llama3           (Meta Llama 3)
 * - llama3:70b       (Llama 3 70B)
 * - mistral          (Mistral 7B)
 * - neural-chat      (通用聊天)
 * - codellama        (代码生成)
 * - phi3             (微软Phi-3)
 * - qwen2            (通义千问)
 *
 * 配置项:
 * - ollama.base_url: Ollama服务地址（默认http://localhost:11434）
 */
@Component
public class OllamaProvider implements ModelProvider {

    private static final Logger log = LoggerFactory.getLogger(OllamaProvider.class);

    /** Ollama服务地址 */
    @Value("${ollama.base_url:http://localhost:11434}")
    private String baseUrl;

    /** REST客户端 */
    private RestClient restClient;

    /** JSON处理 */
    private final ObjectMapper objectMapper;

    public OllamaProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        initRestClient();
    }

    private void initRestClient() {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    @Override
    public String getName() {
        return "ollama";
    }

    @Override
    public List<String> getSupportedModels() {
        return List.of(
            "llama3",
            "llama3:70b",
            "mistral",
            "neural-chat",
            "codellama",
            "phi3",
            "qwen2",
            "mixtral"
        );
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        log.info("Ollama API 调用 - 模型: {}", request.getModel());

        try {
            Map<String, Object> body = new HashMap<>();
            body.put("model", request.getModel());
            body.put("messages", convertMessages(request.getMessages()));
            body.put("stream", false);

            if (request.getTemperature() > 0) {
                body.put("options", Map.of("temperature", request.getTemperature()));
            }

            String response = restClient.post()
                    .uri("/api/chat")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            return parseResponse(response, request.getModel());

        } catch (Exception e) {
            log.error("Ollama API 调用失败", e);
            return createErrorResponse(e.getMessage());
        }
    }

    @Override
    public void chatStream(ChatRequest request, StreamCallback callback) {
        log.info("Ollama 流式调用 - 模型: {}", request.getModel());

        try {
            Map<String, Object> body = new HashMap<>();
            body.put("model", request.getModel());
            body.put("messages", convertMessages(request.getMessages()));
            body.put("stream", true);

            if (request.getTemperature() > 0) {
                body.put("options", Map.of("temperature", request.getTemperature()));
            }

            ChatResponse finalResponse = new ChatResponse();
            finalResponse.setSuccess(true);
            finalResponse.setModel(request.getModel());

            // 流式响应需要特殊处理，这里使用普通调用作为占位
            String response = restClient.post()
                    .uri("/api/chat")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(response);
            JsonNode message = root.get("message");
            if (message != null) {
                callback.onChunk(message.get("content").asText());
                finalResponse.setContent(message.get("content").asText());
            }

            callback.onComplete(finalResponse);

        } catch (Exception e) {
            log.error("Ollama 流式调用失败", e);
            callback.onError(e);
        }
    }

    private List<Map<String, String>> convertMessages(List<Message> messages) {
        return messages.stream()
                .map(msg -> {
                    Map<String, String> map = new HashMap<>();
                    map.put("role", msg.getRole());
                    map.put("content", msg.getContent());
                    return map;
                })
                .collect(Collectors.toList());
    }

    private ChatResponse parseResponse(String responseBody, String model) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);

            ChatResponse response = new ChatResponse();
            response.setSuccess(true);
            response.setModel(model);

            JsonNode message = root.get("message");
            if (message != null) {
                response.setContent(message.get("content").asText());
            }

            response.setFinishReason("stop");

            if (root.has("total_duration")) {
                ChatResponse.TokenUsage usage = new ChatResponse.TokenUsage();
                usage.setPromptTokens(0);
                usage.setCompletionTokens(0);
                usage.setTotalTokens(0);
                response.setUsage(usage);
            }

            return response;

        } catch (Exception e) {
            log.error("解析Ollama响应失败", e);
            return createErrorResponse("响应解析失败: " + e.getMessage());
        }
    }

    private ChatResponse createErrorResponse(String error) {
        ChatResponse response = new ChatResponse();
        response.setSuccess(false);
        response.setError(error);
        return response;
    }

    public List<String> listAvailableModels() {
        try {
            String response = restClient.get()
                    .uri("/api/tags")
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(response);
            JsonNode models = root.get("models");

            List<JsonNode> modelList = objectMapper.convertValue(models,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, JsonNode.class));
            
            return modelList.stream()
                    .map(m -> m.get("name").asText())
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.warn("获取Ollama模型列表失败", e);
            return getSupportedModels();
        }
    }
}