package com.javaclaw.gateway.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.Message;
import com.javaclaw.agents.PiAgentCore;
import com.javaclaw.agents.AgentRequest;
import com.javaclaw.agents.AgentResponse;
import com.javaclaw.sessions.SessionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * 通用聊天API控制器
 *
 * 提供与OpenAI Chat Completions API兼容的聊天接口
 *
 * 端点:
 * - POST /api/chat/completions - 聊天完成（流式/非流式）
 * - GET  /api/models          - 获取可用模型列表
 * - POST /api/sessions        - 创建新会话
 * - GET  /api/sessions/{id}   - 获取会话信息
 * - DELETE /api/sessions/{id}  - 删除会话
 *
 * 请求示例:
 * {
 *   "model": "gpt-4",
 *   "messages": [
 *     {"role": "system", "content": "You are a helpful assistant"},
 *     {"role": "user", "content": "Hello"}
 *   ],
 *   "temperature": 0.7,
 *   "max_tokens": 1000,
 *   "stream": false,
 *   "session_id": "optional_session_id"
 * }
 */
@RestController
@RequestMapping("/api")
public class ChatApiController {

    private static final Logger log = LoggerFactory.getLogger(ChatApiController.class);

    /** AI代理核心 */
    private final PiAgentCore piAgentCore;

    /** 会话管理器 */
    private final SessionManager sessionManager;

    /** JSON序列化工具 */
    private final ObjectMapper objectMapper;

    public ChatApiController(PiAgentCore piAgentCore, SessionManager sessionManager, ObjectMapper objectMapper) {
        this.piAgentCore = piAgentCore;
        this.sessionManager = sessionManager;
        this.objectMapper = objectMapper;
    }

    /**
     * 聊天完成接口
     */
    @PostMapping(value = "/chat/completions",
                consumes = MediaType.APPLICATION_JSON_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
    public CompletableFuture<ResponseEntity<Map<String, Object>>> chatCompletions(
            @RequestBody Map<String, Object> request) {

        return CompletableFuture.supplyAsync(() -> {
            try {
                String model = (String) request.getOrDefault("model", "default");
                @SuppressWarnings("unchecked")
                List<Map<String, String>> messages = (List<Map<String, String>>) request.get("messages");
                Boolean stream = (Boolean) request.getOrDefault("stream", false);
                Double temperature = getDoubleOrDefault(request, "temperature", 0.7);
                Integer maxTokens = getIntOrDefault(request, "max_tokens", 4000);
                String sessionId = (String) request.getOrDefault("session_id", null);

                if (messages == null || messages.isEmpty()) {
                    return ResponseEntity.badRequest()
                        .body(Map.of("error", Map.of(
                            "message", "messages field is required and cannot be empty",
                            "type", "invalid_request_error",
                            "code", "missing_messages"
                        )));
                }

                if (sessionId == null || sessionId.isEmpty()) {
                    sessionId = "api-" + UUID.randomUUID().toString();
                }

                log.info("收到聊天请求 - model: {}, session: {}, messageCount: {}",
                        model, sessionId, messages.size());

                List<Message> agentMessages = convertMessages(messages);

                AgentRequest agentRequest = new AgentRequest();
                agentRequest.setSessionId(sessionId);
                agentRequest.setModel(model);
                agentRequest.setMessages(agentMessages);
                agentRequest.setTemperature(temperature);
                agentRequest.setMaxTokens(maxTokens);

                AgentResponse response = piAgentCore.run(agentRequest).get();

                if (response.getError() != null) {
                    return ResponseEntity.internalServerError()
                        .body(Map.of("error", Map.of(
                            "message", response.getError(),
                            "type", "internal_error",
                            "code", "agent_error"
                        )));
                }

                int promptTokens = estimateTokens(messages);
                int completionTokens = estimateTokens(response.getContent());
                int totalTokens = promptTokens + completionTokens;

                Map<String, Object> responseBody = new LinkedHashMap<>();
                responseBody.put("id", "chatcmpl-" + UUID.randomUUID().toString().substring(0, 8));
                responseBody.put("object", "chat.completion");
                responseBody.put("created", System.currentTimeMillis() / 1000);
                responseBody.put("model", model);
                responseBody.put("choices", List.of(
                    Map.of(
                        "index", 0,
                        "message", Map.of(
                            "role", "assistant",
                            "content", response.getContent() != null ? response.getContent() : ""
                        ),
                        "finish_reason", "stop"
                    )
                ));
                responseBody.put("usage", Map.of(
                    "prompt_tokens", promptTokens,
                    "completion_tokens", completionTokens,
                    "total_tokens", totalTokens
                ));

                return ResponseEntity.ok(responseBody);

            } catch (Exception e) {
                log.error("处理聊天请求时发生错误", e);
                return ResponseEntity.internalServerError()
                    .body(Map.of("error", Map.of(
                        "message", e.getMessage(),
                        "type", "internal_error",
                        "code", "unexpected_error"
                    )));
            }
        });
    }

    @GetMapping("/models")
    public ResponseEntity<Map<String, Object>> listModels() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("object", "list");
        response.put("data", List.of(
            Map.of(
                "id", "default",
                "object", "model",
                "created", 1700000000,
                "owned_by", "javaclaws",
                "permission", List.of(),
                "root", "default",
                "parent", (Object) null
            )
        ));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions")
    public ResponseEntity<Map<String, Object>> createSession(
            @RequestBody(required = false) Map<String, Object> request) {

        String channelId = request != null ? (String) request.getOrDefault("channel_id", "api") : "api";
        String userId = request != null ? (String) request.getOrDefault("user_id", "anonymous") : "anonymous";

        SessionManager.Session session = sessionManager.createSession(channelId, userId);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", session.getSessionId());
        response.put("channel_id", session.getChannelId());
        response.put("user_id", session.getUserId());
        response.put("created_at", session.getCreatedAt().toString());
        response.put("last_active_at", session.getLastActiveAt().toString());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<Map<String, Object>> getSession(@PathVariable String sessionId) {
        SessionManager.Session session = sessionManager.getSession(sessionId);

        if (session == null) {
            return ResponseEntity.notFound().build();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", session.getSessionId());
        response.put("channel_id", session.getChannelId());
        response.put("user_id", session.getUserId());
        response.put("created_at", session.getCreatedAt().toString());
        response.put("last_active_at", session.getLastActiveAt().toString());
        response.put("current_agent_id", session.getCurrentAgentId());

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Map<String, Object>> deleteSession(@PathVariable String sessionId) {
        SessionManager.Session session = sessionManager.getSession(sessionId);

        if (session == null) {
            return ResponseEntity.notFound().build();
        }

        sessionManager.closeSession(sessionId);

        return ResponseEntity.ok(Map.of(
            "id", sessionId,
            "deleted", true,
            "deleted_at", LocalDateTime.now().toString()
        ));
    }

    @GetMapping("/sessions")
    public ResponseEntity<Map<String, Object>> listSessions() {
        return ResponseEntity.ok(Map.of(
            "active_count", sessionManager.getActiveSessionCount(),
            "timestamp", System.currentTimeMillis()
        ));
    }

    private List<Message> convertMessages(List<Map<String, String>> messages) {
        return messages.stream()
            .map(m -> {
                Message msg = new Message();
                msg.setRole(m.getOrDefault("role", "user"));
                msg.setContent(m.getOrDefault("content", ""));
                return msg;
            })
            .collect(Collectors.toList());
    }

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

    private int estimateTokens(String text) {
        if (text == null) return 0;
        return text.length() / 4;
    }

    private int estimateTokens(List<Map<String, String>> messages) {
        int total = 0;
        for (Map<String, String> msg : messages) {
            total += estimateTokens(msg.get("content"));
        }
        return total;
    }
}
