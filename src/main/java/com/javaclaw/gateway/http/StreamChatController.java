package com.javaclaw.gateway.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.Message;
import com.javaclaw.agents.PiAgentCore;
import com.javaclaw.agents.model.ChatRequest;
import com.javaclaw.agents.model.ChatResponse;
import com.javaclaw.agents.ModelRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 流式聊天控制器
 *
 * 提供 Server-Sent Events (SSE) 格式的流式输出
 *
 * 端点:
 * - POST /api/chat/stream - 流式聊天完成
 *
 * SSE格式:
 * event: message
 * data: {"id":"...","delta":"...","done":false}
 *
 * event: done
 * data: {"id":"...","usage":{...}}
 *
 * 客户端示例(JavaScript):
 * ```javascript
 * const eventSource = new EventSource('/api/chat/stream', {
 *   method: 'POST',
 *   headers: {'Content-Type': 'application/json'},
 *   body: JSON.stringify({model: 'gpt-4', messages: [{role: 'user', content: 'Hello'}]})
 * });
 *
 * eventSource.addEventListener('message', (e) => {
 *   const data = JSON.parse(e.data);
 *   if (!data.done) {
 *     console.log(data.delta);  // 增量文本
 *   }
 * });
 * ```
 */
@RestController
@RequestMapping("/api/chat")
public class StreamChatController {

    private static final Logger log = LoggerFactory.getLogger(StreamChatController.class);

    /** AI代理核心 */
    private final PiAgentCore piAgentCore;

    /** 模型路由器 */
    private final ModelRouter modelRouter;

    /** JSON处理 */
    private final ObjectMapper objectMapper;

    /** 异步执行器 */
    private final ExecutorService executor = Executors.newCachedThreadPool();

    /** 流式超时时间（毫秒） */
    private static final long STREAM_TIMEOUT = 300_000L; // 5分钟

    public StreamChatController(PiAgentCore piAgentCore, ModelRouter modelRouter, ObjectMapper objectMapper) {
        this.piAgentCore = piAgentCore;
        this.modelRouter = modelRouter;
        this.objectMapper = objectMapper;
    }

    /**
     * 流式聊天完成接口
     *
     * @param request 聊天请求
     * @return SseEmitter 流式响应
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@RequestBody Map<String, Object> request) {
        // 创建SSE发射器
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT);

        // 生成唯一的响应ID
        String responseId = "chatcmpl-" + UUID.randomUUID().toString().substring(0, 8);

        // 异步执行流式生成
        executor.submit(() -> {
            try {
                // 解析请求参数
                String model = (String) request.getOrDefault("model", "default");
                @SuppressWarnings("unchecked")
                List<Map<String, String>> messages = (List<Map<String, String>>) request.get("messages");
                Double temperature = getDoubleOrDefault(request, "temperature", 0.7);
                Integer maxTokens = getIntOrDefault(request, "max_tokens", 4000);

                if (messages == null || messages.isEmpty()) {
                    sendError(emitter, responseId, "messages cannot be empty");
                    return;
                }

                log.info("Stream request - model: {}, messages: {}", model, messages.size());

                // 转换消息格式
                List<Message> agentMessages = messages.stream()
                        .map(m -> {
                            Message msg = new Message();
                            msg.setRole(m.getOrDefault("role", "user"));
                            msg.setContent(m.getOrDefault("content", ""));
                            return msg;
                        })
                        .toList();

                // 构建聊天请求
                ChatRequest chatRequest = ChatRequest.builder()
                        .model(model)
                        .messages(agentMessages)
                        .temperature(temperature)
                        .maxTokens(maxTokens)
                        .stream(true)
                        .build();

                // 流式回调 - 处理增量数据
                Consumer<String> onChunk = (chunk) -> {
                    try {
                        String data = objectMapper.writeValueAsString(Map.of(
                                "id", responseId,
                                "object", "chat.completion.chunk",
                                "created", System.currentTimeMillis() / 1000,
                                "model", model,
                                "choices", List.of(Map.of(
                                        "index", 0,
                                        "delta", Map.of("content", chunk),
                                        "finish_reason", (Object) null
                                ))
                        ));

                        emitter.send(SseEmitter.event()
                                .name("message")
                                .data(data));

                    } catch (IOException e) {
                        log.error("Failed to send SSE event", e);
                    }
                };

                // 流式回调 - 处理完成
                Consumer<ChatResponse> onComplete = (finalResponse) -> {
                    try {
                        String doneData = objectMapper.writeValueAsString(Map.of(
                                "id", responseId,
                                "object", "chat.completion",
                                "created", System.currentTimeMillis() / 1000,
                                "model", model,
                                "choices", List.of(Map.of(
                                        "index", 0,
                                        "delta", Map.of(),
                                        "finish_reason", "stop"
                                )),
                                "usage", finalResponse.getUsage() != null ?
                                        finalResponse.getUsage() :
                                        Map.of("prompt_tokens", 0, "completion_tokens", 0, "total_tokens", 0)
                        ));

                        emitter.send(SseEmitter.event()
                                .name("done")
                                .data(doneData));

                        emitter.complete();

                    } catch (IOException e) {
                        log.error("Failed to send done event", e);
                        emitter.completeWithError(e);
                    }
                };

                // 流式回调 - 处理错误
                Consumer<Throwable> onError = (error) -> {
                    log.error("Stream generation failed", error);
                    try {
                        sendError(emitter, responseId, error.getMessage());
                    } catch (IOException e) {
                        emitter.completeWithError(e);
                    }
                };

                // 执行流式生成
                modelRouter.chatStream(chatRequest, onChunk, onComplete, onError);

            } catch (Exception e) {
                log.error("Failed to process stream request", e);
                try {
                    sendError(emitter, responseId, e.getMessage());
                } catch (IOException ex) {
                    emitter.completeWithError(ex);
                }
            }
        });

        // 处理超时回调
        emitter.onTimeout(() -> {
            log.warn("Stream request timeout: {}", responseId);
            try {
                sendError(emitter, responseId, "Request timeout");
            } catch (IOException e) {
                log.error("Failed to send timeout error", e);
            }
        });

        emitter.onCompletion(() -> {
            log.debug("Stream request completed: {}", responseId);
        });

        emitter.onError(e -> {
            log.error("SSE error: {}", responseId, e);
        });

        return emitter;
    }

    /**
     * 发送错误事件
     */
    private void sendError(SseEmitter emitter, String responseId, String error) throws IOException {
        String data = objectMapper.writeValueAsString(Map.of(
                "error", Map.of(
                        "message", error,
                        "type", "internal_error",
                        "code", "stream_error"
                )
        ));

        emitter.send(SseEmitter.event()
                .name("error")
                .data(data));
        emitter.complete();
    }

    // ========== 辅助方法 ==========

    private Double getDoubleOrDefault(Map<String, Object> map, String key, Double defaultValue) {
        Object value = map.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private Integer getIntOrDefault(Map<String, Object> map, String key, Integer defaultValue) {
        Object value = map.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(value.toString());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
