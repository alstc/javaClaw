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

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * OpenAI 模型提供者
 *
 * 支持的模型:
 * - gpt-4o         (最新多模态)
 * - gpt-4-turbo    (快速版GPT-4)
 * - gpt-4          (标准GPT-4)
 * - gpt-3.5-turbo  (快速且便宜)
 *
 * 配置项:
 * - openai.api_key: API密钥
 * - openai.base_url: API基础URL（可选，默认官方）
 */
@Component
public class OpenAiProvider implements ModelProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiProvider.class);

    /** API密钥 */
    @Value("${openai.api_key:}")
    private String apiKey;

    /** API基础URL */
    @Value("${openai.base_url:https://api.openai.com}")
    private String baseUrl;

    /** REST客户端 */
    private final RestClient restClient;

    /** JSON处理 */
    private final ObjectMapper objectMapper;

    public OpenAiProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder()
                .baseUrl("https://api.openai.com")
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .build();
    }

    @Override
    public String getName() {
        return "openai";
    }

    @Override
    public List<String> getSupportedModels() {
        return List.of(
                "gpt-4o",
                "gpt-4o-mini",
                "gpt-4-turbo",
                "gpt-4",
                "gpt-3.5-turbo"
        );
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        log.info("OpenAI API 调用 - 模型: {}", request.getModel());

        try {
            // 构建请求体
            Map<String, Object> body = buildRequestBody(request);

            // 发送请求
            String response = restClient.post()
                    .uri("/v1/chat/completions")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            return parseResponse(response);

        } catch (Exception e) {
            log.error("OpenAI API 调用失败", e);
            return createErrorResponse(e.getMessage());
        }
    }

    @Override
    public void chatStream(ChatRequest request, StreamCallback callback) {
        log.info("OpenAI 流式 API 调用 - 模型: {}", request.getModel());

        StringBuilder fullContent = new StringBuilder();
        String finishReason = null;

        try {
            // 构建请求体
            Map<String, Object> body = buildRequestBody(request);
            body.put("stream", true);

            // 使用 Java 原生 HttpURLConnection 实现 SSE 流式读取
            String jsonBody = objectMapper.writeValueAsString(body);

            java.net.URL url = new java.net.URL("https://api.openai.com/v1/chat/completions");
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();

            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            conn.setRequestProperty("Accept", "text/event-stream");
            conn.setDoOutput(true);
            conn.setConnectTimeout(30000);
            conn.setReadTimeout(300000);

            // 发送请求体
            try (java.io.OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                throw new RuntimeException("HTTP " + responseCode + ": " + conn.getResponseMessage());
            }

            // 读取流式响应
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {

                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("data: ")) {
                        String data = line.substring(6);

                        // 检查是否结束
                        if ("[DONE]".equals(data)) {
                            ChatResponse finalResponse = new ChatResponse();
                            finalResponse.setSuccess(true);
                            finalResponse.setContent(fullContent.toString());
                            finalResponse.setModel(request.getModel());
                            finalResponse.setFinishReason(finishReason);
                            callback.onComplete(finalResponse);
                            return;
                        }

                        // 解析SSE数据
                        try {
                            JsonNode chunk = objectMapper.readTree(data);
                            String delta = extractDelta(chunk);
                            if (delta != null && !delta.isEmpty()) {
                                fullContent.append(delta);
                                callback.onChunk(delta);
                            }
                            if (chunk.has("choices") && chunk.get("choices").size() > 0) {
                                JsonNode choice = chunk.get("choices").get(0);
                                if (choice.has("finish_reason") && !choice.get("finish_reason").isNull()) {
                                    finishReason = choice.get("finish_reason").asText();
                                }
                            }
                        } catch (Exception e) {
                            log.debug("解析流式chunk失败: {}", data);
                        }
                    }
                }
            }

            // 正常结束但未收到 [DONE]
            ChatResponse finalResponse = new ChatResponse();
            finalResponse.setSuccess(true);
            finalResponse.setContent(fullContent.toString());
            finalResponse.setModel(request.getModel());
            finalResponse.setFinishReason(finishReason);
            callback.onComplete(finalResponse);

        } catch (Exception e) {
            log.error("OpenAI 流式调用失败", e);
            callback.onError(e);
        }
    }

    /**
     * 构建请求体
     */
    private Map<String, Object> buildRequestBody(ChatRequest request) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", request.getModel());
        body.put("messages", convertMessages(request.getMessages()));
        body.put("temperature", request.getTemperature());
        body.put("max_tokens", request.getMaxTokens());
        return body;
    }

    /**
     * 从流式chunk中提取增量文本
     */
    private String extractDelta(JsonNode chunk) {
        if (chunk.has("choices") && chunk.get("choices").size() > 0) {
            JsonNode choice = chunk.get("choices").get(0);
            if (choice.has("delta") && choice.get("delta").has("content")) {
                return choice.get("delta").get("content").asText();
            }
        }
        return null;
    }

    /**
     * 将内部消息格式转换为OpenAI格式
     */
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

    /**
     * 解析OpenAI响应
     */
    private ChatResponse parseResponse(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);

            // 检查错误
            if (root.has("error")) {
                String error = root.get("error").get("message").asText();
                return createErrorResponse(error);
            }

            ChatResponse response = new ChatResponse();
            response.setSuccess(true);
            response.setModel(root.get("model").asText());

            // 提取内容
            JsonNode choices = root.get("choices");
            if (choices != null && choices.isArray() && choices.size() > 0) {
                JsonNode choice = choices.get(0);
                response.setContent(choice.get("message").get("content").asText());
                response.setFinishReason(choice.get("finish_reason").asText());
            }

            // 提取使用统计
            if (root.has("usage")) {
                JsonNode usage = root.get("usage");
                ChatResponse.TokenUsage tokenUsage = new ChatResponse.TokenUsage();
                tokenUsage.setPromptTokens(usage.get("prompt_tokens").asInt());
                tokenUsage.setCompletionTokens(usage.get("completion_tokens").asInt());
                tokenUsage.setTotalTokens(usage.get("total_tokens").asInt());
                response.setUsage(tokenUsage);
            }

            return response;

        } catch (Exception e) {
            log.error("解析OpenAI响应失败", e);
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