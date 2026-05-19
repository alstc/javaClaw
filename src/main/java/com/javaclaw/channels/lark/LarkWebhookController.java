package com.javaclaw.channels.lark;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.AgentRequest;
import com.javaclaw.agents.AgentResponse;
import com.javaclaw.agents.PiAgentCore;
import com.javaclaw.channels.ChannelPlugin;
import com.javaclaw.sessions.SessionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞书消息回调控制器
 *
 * 处理飞书开放平台的事件回调
 * 支持的事件类型:
 * - im.message.receive_v1: 接收消息事件
 *
 * 配置项:
 * - lark.webhook_path: Webhook端点路径（默认/webhook/lark）
 * - lark.verification_token: 事件验证令牌
 * - lark.encrypt_key: 消息加密密钥（可选）
 *
 * 使用说明:
 * 1. 在飞书开放平台配置事件订阅
 * 2. 设置请求URL: https://your-domain.com/webhook/lark
 * 3. 启用 "接收消息" 事件权限
 */
@RestController
@RequestMapping("/webhook/lark")
public class LarkWebhookController {

    private static final Logger log = LoggerFactory.getLogger(LarkWebhookController.class);

    /** 验证令牌 */
    @Value("${lark.verification_token:}")
    private String verificationToken;

    /** 加密密钥 */
    @Value("${lark.encrypt_key:}")
    private String encryptKey;

    /** 飞书通道 */
    private final LarkChannel larkChannel;

    /** Agent核心 */
    private final PiAgentCore piAgentCore;

    /** 会话管理器 */
    private final SessionManager sessionManager;

    /** JSON处理 */
    private final ObjectMapper objectMapper;

    /** HTTP客户端 */
    private final RestTemplate restTemplate;

    /** 已处理的消息ID（用于去重） */
    private final Map<String, Long> processedMessages = new ConcurrentHashMap<>();

    /** 消息去重时间窗口（毫秒） */
    private static final long DEDUP_WINDOW_MS = 5000;

    public LarkWebhookController(
            LarkChannel larkChannel,
            PiAgentCore piAgentCore,
            SessionManager sessionManager,
            ObjectMapper objectMapper) {
        this.larkChannel = larkChannel;
        this.piAgentCore = piAgentCore;
        this.sessionManager = sessionManager;
        this.objectMapper = objectMapper;
        this.restTemplate = new RestTemplate();
    }

    /**
     * URL验证接口
     *
     * 飞书在配置事件订阅时会调用此接口验证URL
     */
    @GetMapping
    public ResponseEntity<Map<String, String>> verifyUrl(
            @RequestParam("challenge") String challenge) {
        log.info("收到飞书URL验证请求，challenge: {}", challenge);
        return ResponseEntity.ok(Map.of("challenge", challenge));
    }

    /**
     * 接收事件回调
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> handleEvent(@RequestBody String payload) {
        try {
            log.debug("收到飞书事件回调: {}", payload);

            JsonNode json = objectMapper.readTree(payload);

            // 验证请求
            if (verificationToken != null && !verificationToken.isEmpty()) {
                if (!verifyRequest(json)) {
                    log.warn("飞书事件验证失败");
                    return ResponseEntity.status(401).body(Map.of("code", 401, "msg", "验证失败"));
                }
            }

            // 解密消息
            if (encryptKey != null && !encryptKey.isEmpty() && json.has("encrypt")) {
                payload = decryptMessage(json.get("encrypt").asText());
                json = objectMapper.readTree(payload);
            }

            // 处理事件消息
            if (json.has("event")) {
                return handleEventMessage(json);
            }

            // 处理URL验证
            if (json.has("challenge")) {
                return ResponseEntity.ok(Map.of("challenge", json.get("challenge").asText()));
            }

            return ResponseEntity.ok(Map.of("code", 0, "msg", "success"));

        } catch (Exception e) {
            log.error("处理飞书事件失败", e);
            return ResponseEntity.ok(Map.of("code", 1, "msg", e.getMessage()));
        }
    }

    /**
     * 处理消息事件
     */
    private ResponseEntity<Map<String, Object>> handleEventMessage(JsonNode json) {
        String eventType = json.get("event_type").asText();

        switch (eventType) {
            case "im.message.receive_v1":
                return handleMessageReceive(json.get("event"));
            default:
                log.debug("未处理的事件类型: {}", eventType);
                return ResponseEntity.ok(Map.of("code", 0, "msg", "未处理的事件类型"));
        }
    }

    /**
     * 处理接收消息事件
     */
    private ResponseEntity<Map<String, Object>> handleMessageReceive(JsonNode event) {
        try {
            JsonNode message = event.get("message");

            // 消息去重
            String messageId = message.get("message_id").asText();
            if (isDuplicateMessage(messageId)) {
                log.debug("跳过重复消息: {}", messageId);
                return ResponseEntity.ok(Map.of("code", 0, "msg", "duplicate"));
            }

            // 忽略机器人自己的消息
            if (event.has("sender")) {
                JsonNode sender = event.get("sender");
                if (sender.has("sender_type") && "app".equals(sender.get("sender_type").asText())) {
                    log.debug("忽略机器人自身消息");
                    return ResponseEntity.ok(Map.of("code", 0, "msg", "ignored"));
                }
            }

            // 解析消息内容
            String content = message.get("content").asText();
            JsonNode contentJson = objectMapper.readTree(content);

            // 构建Agent请求
            AgentRequest request = new AgentRequest();
            request.setChannelId("lark");
            request.setMessageId(messageId);

            // 设置用户信息
            if (event.has("sender")) {
                request.setUserId(event.get("sender").get("sender_id").get("open_id").asText());
            }

            // 设置会话ID
            String chatType = message.get("chat_type").asText();
            String chatId = message.get("chat_id").asText();
            if ("group".equals(chatType)) {
                request.setSessionId("lark:group:" + chatId);
            } else {
                request.setSessionId("lark:dm:" + request.getUserId());
            }

            // 构建消息列表
            String text = extractTextContent(contentJson);
            request.setMessages(List.of(
                new com.javaclaw.agents.Message() {{
                    setRole("user");
                    setContent(text);
                }}
            ));

            // 调用Agent处理
            AgentResponse response = piAgentCore.run(request).join();

            // 发送回复
            if (response.getContent() != null && !response.getContent().isEmpty()) {
                sendReply(chatId, response.getContent());
            }

            return ResponseEntity.ok(Map.of("code", 0, "msg", "success"));

        } catch (Exception e) {
            log.error("处理消息接收事件失败", e);
            return ResponseEntity.ok(Map.of("code", 1, "msg", e.getMessage()));
        }
    }

    /**
     * 从飞书消息中提取文本内容
     */
    private String extractTextContent(JsonNode content) {
        if (content.has("text")) {
            return content.get("text").asText();
        }
        return content.toString();
    }

    /**
     * 发送回复消息
     */
    private void sendReply(String chatId, String text) {
        try {
            ChannelPlugin.ChannelMessage message = new ChannelPlugin.ChannelMessage();
            message.setGroupId(chatId);
            message.setText(text);
            larkChannel.sendMessage(message);
        } catch (Exception e) {
            log.error("发送飞书回复失败", e);
        }
    }

    /**
     * 验证请求
     */
    private boolean verifyRequest(JsonNode json) {
        if (!json.has("token")) {
            return false;
        }
        return verificationToken.equals(json.get("token").asText());
    }

    /**
     * 解密消息
     */
    private String decryptMessage(String encrypted) {
        // TODO: 实现AES解密
        return encrypted;
    }

    /**
     * 检查是否为重复消息
     */
    private boolean isDuplicateMessage(String messageId) {
        long now = System.currentTimeMillis();
        Long lastTime = processedMessages.get(messageId);

        if (lastTime != null && now - lastTime < DEDUP_WINDOW_MS) {
            return true;
        }

        processedMessages.put(messageId, now);

        // 清理过期记录
        if (processedMessages.size() > 10000) {
            processedMessages.entrySet().removeIf(entry -> now - entry.getValue() > DEDUP_WINDOW_MS);
        }

        return false;
    }
}