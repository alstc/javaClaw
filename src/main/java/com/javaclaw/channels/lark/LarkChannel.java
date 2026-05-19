package com.javaclaw.channels.lark;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.agents.Message;
import com.javaclaw.channels.ChannelPlugin;
import com.javaclaw.sessions.SessionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import jakarta.annotation.PostConstruct;
import java.util.*;

/**
 * 飞书（Lark）通道实现
 *
 * 支持两种接入方式:
 * 1. 应用机器人 - 完整功能，支持接收和处理消息
 * 2. 自定义机器人 - 简单推送，仅支持发送消息
 *
 * 配置项:
 * - lark.app_id: 应用 ID
 * - lark.app_secret: 应用密钥
 * - lark.bot_name: 机器人名称
 * - lark.verification_token: 事件订阅的验证令牌
 * - lark.encrypt_key: 加密密钥（可选）
 *
 * API文档: https://open.feishu.cn/document/
 */
@Component
public class LarkChannel implements ChannelPlugin.ChannelPluginInterface {

    private static final Logger log = LoggerFactory.getLogger(LarkChannel.class);

    /** 应用 ID */
    @Value("${lark.app_id:}")
    private String appId;

    /** 应用密钥 */
    @Value("${lark.app_secret:}")
    private String appSecret;

    /** 机器人名称 */
    @Value("${lark.bot_name:JavaClaw Bot}")
    private String botName;

    /** 是否启用 */
    @Value("${lark.enabled:false}")
    private boolean enabled;

    /** 会话管理器 */
    private final SessionManager sessionManager;

    /** JSON处理 */
    private final ObjectMapper objectMapper;

    /** HTTP客户端 */
    private final RestTemplate restTemplate;

    /** 访问令牌（缓存） */
    private String accessToken;

    /** 令牌过期时间 */
    private long tokenExpiresAt;

    public LarkChannel(SessionManager sessionManager, ObjectMapper objectMapper) {
        this.sessionManager = sessionManager;
        this.objectMapper = objectMapper;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public String getId() {
        return "lark";
    }

    @Override
    public String getLabel() {
        return "飞书 (Lark)";
    }

    @Override
    public boolean supportsDm() {
        return true;
    }

    @Override
    public boolean supportsGroup() {
        return true;
    }

    @Override
    public List<String> getCapabilities() {
        return Arrays.asList(
            "text_message",
            "rich_text",
            "interactive_card",
            "mention_user",
            "mention_all",
            "quote_reply"
        );
    }

    @Override
    public void start() throws Exception {
        if (!enabled) {
            log.info("飞书通道已禁用");
            return;
        }

        if (appId == null || appId.isEmpty()) {
            log.warn("飞书 App ID 未配置，跳过启动");
            return;
        }

        // 获取访问令牌
        getAccessToken();
        log.info("飞书通道启动成功，机器人: {}", botName);
    }

    @Override
    public void stop() throws Exception {
        log.info("飞书通道已停止");
    }

    @Override
    public void sendMessage(ChannelPlugin.ChannelMessage message) throws Exception {
        // 根据消息类型发送
        if (message.getText() != null && !message.getText().isEmpty()) {
            sendTextMessage(message);
        }
    }

    @Override
    public ChannelPlugin.ChannelMessage normalize(Object rawMessage) {
        try {
            JsonNode json = objectMapper.valueToTree(rawMessage);
            ChannelPlugin.ChannelMessage message = new ChannelPlugin.ChannelMessage();
            message.setChannelId("lark");

            // 处理不同类型的消息
            if (json.has("msg_type")) {
                String msgType = json.get("msg_type").asText();

                switch (msgType) {
                    case "text":
                        return normalizeTextMessage(json, message);
                    case "post":
                        return normalizePostMessage(json, message);
                    case "card":
                        return normalizeCardMessage(json, message);
                    default:
                        log.debug("未知的飞书消息类型: {}", msgType);
                }
            }

            // 处理事件回调格式
            if (json.has("event")) {
                return normalizeEventMessage(json);
            }

            return message;
        } catch (Exception e) {
            log.error("解析飞书消息失败", e);
            return null;
        }
    }

    // ========== 私有方法 ==========

    /**
     * 获取访问令牌
     */
    private synchronized String getAccessToken() throws Exception {
        // 检查缓存的令牌是否有效
        if (accessToken != null && System.currentTimeMillis() < tokenExpiresAt) {
            return accessToken;
        }

        String url = "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";

        Map<String, String> body = Map.of(
            "app_id", appId,
            "app_secret", appSecret
        );

        String response = restTemplate.postForObject(url, body, String.class);
        JsonNode json = objectMapper.readTree(response);

        if ("0".equals(json.get("code").asText())) {
            accessToken = json.get("tenant_access_token").asText();
            tokenExpiresAt = System.currentTimeMillis() + (json.get("expire").asLong() - 60) * 1000;
            log.debug("获取飞书访问令牌成功");
            return accessToken;
        } else {
            throw new Exception("获取飞书访问令牌失败: " + json.get("msg").asText());
        }
    }

    /**
     * 发送文本消息
     */
    private void sendTextMessage(ChannelPlugin.ChannelMessage message) throws Exception {
        String url = "https://open.feishu.cn/open-apis/im/v1/messages?receive_id_type=chat_id";

        Map<String, Object> body = new HashMap<>();
        body.put("receive_id", message.getGroupId());
        body.put("msg_type", "text");
        body.put("content", Map.of("text", message.getText()));

        sendRequest(url, body);
    }

    /**
     * 发送富文本消息
     */
    private void sendRichTextMessage(ChannelPlugin.ChannelMessage message) throws Exception {
        String url = "https://open.feishu.cn/open-apis/im/v1/messages?receive_id_type=chat_id";

        // 构建飞书富文本格式
        Map<String, Object> body = new HashMap<>();
        body.put("receive_id", message.getGroupId());
        body.put("msg_type", "post");

        Map<String, Object> content = new HashMap<>();
        content.put("zh_cn", Map.of(
            "title", message.getText(),
            "content", List.of(
                List.of(Map.of(
                    "tag", "text",
                    "text", message.getText()
                ))
            )
        ));

        body.put("content", objectMapper.writeValueAsString(content));

        sendRequest(url, body);
    }

    /**
     * 发送消息卡片
     */
    private void sendCardMessage(ChannelPlugin.ChannelMessage message) throws Exception {
        String url = "https://open.feishu.cn/open-apis/im/v1/messages?receive_id_type=chat_id";

        Map<String, Object> body = new HashMap<>();
        body.put("receive_id", message.getGroupId());
        body.put("msg_type", "interactive");

        // 构建卡片消息
        Map<String, Object> card = new HashMap<>();
        card.put("config", Map.of("wide_screen_mode", true));

        List<Map<String, Object>> elements = new ArrayList<>();
        elements.add(Map.of(
            "tag", "div",
            "text", Map.of(
                "content", message.getText(),
                "tag", "lark_md"
            )
        ));

        card.put("elements", elements);
        card.put("header", Map.of(
            "template", "blue",
            "title", Map.of(
                "content", "JavaClaw Bot",
                "tag", "plain_text"
            )
        ));

        body.put("content", objectMapper.writeValueAsString(card));

        sendRequest(url, body);
    }

    /**
     * 发送@mention 用户的消息
     */
    private void sendMentionMessage(ChannelPlugin.ChannelMessage message, String userId, String userName) throws Exception {
        String url = "https://open.feishu.cn/open-apis/im/v1/messages?receive_id_type=chat_id";

        Map<String, Object> body = new HashMap<>();
        body.put("receive_id", message.getGroupId());
        body.put("msg_type", "text");

        // 构建包含 @mention 的文本
        String text = "<at user_id=\"" + userId + "\">" + userName + "</at> " + message.getText();
        body.put("content", Map.of("text", text));

        sendRequest(url, body);
    }

    /**
     * 发送请求到飞书 API
     */
    private void sendRequest(String url, Map<String, Object> body) throws Exception {
        String token = getAccessToken();

        var request = new org.springframework.http.HttpEntity<>(body);
        request.getHeaders().set("Authorization", "Bearer " + token);
        request.getHeaders().set("Content-Type", "application/json");

        String response = restTemplate.postForObject(url, request, String.class);
        JsonNode json = objectMapper.readTree(response);

        if (!"0".equals(json.get("code").asText())) {
            throw new Exception("飞书API调用失败: " + json.get("msg").asText());
        }
    }

    /**
     * 规范化文本消息
     */
    private ChannelPlugin.ChannelMessage normalizeTextMessage(JsonNode json, ChannelPlugin.ChannelMessage message) {
        message.setMessageId(json.get("message_id").asText());
        message.setText(json.get("content").get("text").asText());
        message.setTimestamp(json.has("create_time") ? json.get("create_time").asLong() : System.currentTimeMillis());

        // 解析发送者信息
        if (json.has("sender")) {
            message.setUserId(json.get("sender").get("sender_id").get("open_id").asText());
            message.setUserName(json.get("sender").has("sender_type") ?
                json.get("sender").get("sender_type").asText() : "unknown");
        }

        // 解析群组信息
        if (json.has("chat_id")) {
            message.setGroup(true);
            message.setGroupId(json.get("chat_id").asText());
        }

        return message;
    }

    /**
     * 规范化富文本消息
     */
    private ChannelPlugin.ChannelMessage normalizePostMessage(JsonNode json, ChannelPlugin.ChannelMessage message) {
        // 富文本消息的规范化处理
        message.setMessageId(json.get("message_id").asText());
        message.setTimestamp(json.has("create_time") ? json.get("create_time").asLong() : System.currentTimeMillis());

        // 提取富文本内容
        try {
            String content = json.get("content").asText();
            JsonNode postContent = objectMapper.readTree(content);
            if (postContent.has("zh_cn")) {
                JsonNode zhCn = postContent.get("zh_cn");
                if (zhCn.has("title")) {
                    // 提取标题和内容
                }
            }
        } catch (Exception e) {
            log.debug("解析富文本内容失败", e);
        }

        return normalizeTextMessage(json, message);
    }

    /**
     * 规范化卡片消息
     */
    private ChannelPlugin.ChannelMessage normalizeCardMessage(JsonNode json, ChannelPlugin.ChannelMessage message) {
        // 卡片消息的规范化处理
        return normalizeTextMessage(json, message);
    }

    /**
     * 规范化事件回调消息
     */
    private ChannelPlugin.ChannelMessage normalizeEventMessage(JsonNode json) {
        ChannelPlugin.ChannelMessage message = new ChannelPlugin.ChannelMessage();
        message.setChannelId("lark");

        JsonNode event = json.get("event");
        String eventType = json.get("event_type").asText();

        switch (eventType) {
            case "im.message.receive_v1":
                return normalizeReceiveEvent(event, message);
            default:
                log.debug("未处理的事件类型: {}", eventType);
                return message;
        }
    }

    /**
     * 处理消息接收事件
     */
    private ChannelPlugin.ChannelMessage normalizeReceiveEvent(JsonNode event, ChannelPlugin.ChannelMessage message) {
        JsonNode messageData = event.get("message");

        message.setMessageId(messageData.get("message_id").asText());
        message.setText(messageData.get("content").asText());

        // 消息类型
        String msgType = messageData.get("msg_type").asText();
        message.setMessageId(msgType + ":" + message.getMessageId());

        // 发送者信息
        JsonNode sender = event.get("sender");
        if (sender != null) {
            message.setUserId(sender.get("sender_id").get("open_id").asText());
            message.setUserName(sender.has("tenants") ?
                sender.get("tenants").asText() : "unknown");
        }

        // 群组信息
        String chatType = messageData.get("chat_type").asText();
        message.setGroup("group".equals(chatType));
        if (message.isGroup()) {
            message.setGroupId(messageData.get("chat_id").asText());
        }

        message.setTimestamp(messageData.has("create_time") ?
            messageData.get("create_time").asLong() : System.currentTimeMillis());

        return message;
    }
}