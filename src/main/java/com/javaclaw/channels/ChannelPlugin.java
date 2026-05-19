package com.javaclaw.channels;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 通道插件接口和注册表 - 消息通道抽象层
 *
 * 功能说明:
 * 1. ChannelPluginInterface: 定义所有消息通道的通用规范
 * 2. ChannelRegistry: 管理已注册的通道插件
 * 3. ChannelMessage: 统一的消息数据结构
 *
 * 支持的通道类型:
 * - telegram: Telegram Bot
 * - discord: Discord Bot
 * - slack: Slack Bot
 * - whatsapp: WhatsApp Web
 * - signal: Signal Messenger
 * - webchat: Web聊天界面
 *
 * 消息流程:
 * 外部消息 -> ChannelPlugin.normalize() -> ChannelMessage -> Agent处理
 */
@Component
public class ChannelPlugin {

    private static final Logger log = LoggerFactory.getLogger(ChannelPlugin.class);

    /**
     * 通道插件接口
     *
     * 所有消息通道（Telegram、Discord等）都必须实现此接口
     * 用于统一不同通道的差异化处理
     */
    public interface ChannelPluginInterface {

        /**
         * 获取通道唯一标识符
         * 例如: "telegram", "discord", "slack"
         */
        String getId();

        /**
         * 获取通道显示名称
         * 例如: "Telegram Bot", "Discord Bot"
         */
        String getLabel();

        /**
         * 启动通道连接
         * 建立与外部服务的连接
         */
        void start() throws Exception;

        /**
         * 停止通道连接
         * 清理资源并断开连接
         */
        void stop() throws Exception;

        /**
         * 发送消息到通道
         */
        void sendMessage(ChannelMessage message) throws Exception;

        /**
         * 规范化原始消息
         *
         * 将各个通道的特定格式转换为统一的ChannelMessage
         */
        ChannelMessage normalize(Object rawMessage);

        /**
         * 是否支持私信（单聊）
         */
        boolean supportsDm();

        /**
         * 是否支持群组
         */
        boolean supportsGroup();

        /**
         * 获取通道能力列表
         */
        List<String> getCapabilities();
    }

    /**
     * 通道注册表 - 管理所有已注册的通道插件
     *
     * 功能:
     * 1. 注册新的通道插件
     * 2. 激活/停用通道
     * 3. 查询通道状态
     *
     * 线程安全:
     * 使用ConcurrentHashMap保证并发安全
     */
    @Component
    public static class ChannelRegistry {

        private static final Logger log = LoggerFactory.getLogger(ChannelRegistry.class);

        /** 已注册的通道插件 */
        private final Map<String, ChannelPluginInterface> channels = new ConcurrentHashMap<>();

        /** 当前激活的通道 */
        private final Map<String, ChannelPluginInterface> activeChannels = new ConcurrentHashMap<>();

        /**
         * 注册通道插件
         */
        public void registerChannel(ChannelPluginInterface plugin) {
            channels.put(plugin.getId(), plugin);
            log.info("已注册通道插件: {}", plugin.getId());
        }

        /**
         * 获取通道插件
         */
        public ChannelPluginInterface getChannel(String channelId) {
            return channels.get(channelId);
        }

        /**
         * 激活通道
         */
        public void activateChannel(String channelId) throws Exception {
            ChannelPluginInterface plugin = channels.get(channelId);
            if (plugin != null && !activeChannels.containsKey(channelId)) {
                plugin.start();
                activeChannels.put(channelId, plugin);
                log.info("已激活通道: {}", channelId);
            }
        }

        /**
         * 停用通道
         */
        public void deactivateChannel(String channelId) {
            ChannelPluginInterface plugin = activeChannels.remove(channelId);
            if (plugin != null) {
                try {
                    plugin.stop();
                } catch (Exception e) {
                    log.error("停止通道时发生错误: {}", channelId, e);
                }
                log.info("已停用通道: {}", channelId);
            }
        }

        /**
         * 获取已注册通道数量
         */
        public int getRegisteredCount() {
            return channels.size();
        }

        /**
         * 获取活跃通道数量
         */
        public int getActiveCount() {
            return activeChannels.size();
        }
    }

    /**
     * 通道消息 - 统一的消息数据结构
     *
     * 设计目的:
     * 统一不同消息通道的消息格式，使上层处理逻辑与具体通道解耦
     *
     * 字段说明:
     * - messageId: 消息唯一标识
     * - channelId: 通道ID
     * - userId/userName: 发送者信息
     * - text: 消息文本内容
     * - threadId: 线程/话题ID
     * - attachments: 附件
     * - timestamp: 时间戳
     * - isGroup: 是否为群组消息
     * - groupId/groupName: 群组信息
     */
    public static class ChannelMessage {
        /** 消息唯一标识 */
        private String messageId;

        /** 所属通道ID */
        private String channelId;

        /** 发送者用户ID */
        private String userId;

        /** 发送者用户名 */
        private String userName;

        /** 消息文本内容 */
        private String text;

        /** 线程/话题ID */
        private String threadId;

        /** 回复的消息ID */
        private String replyToId;

        /** 附件列表 */
        private List<Attachment> attachments;

        /** 消息时间戳（毫秒） */
        private long timestamp;

        /** 是否为群组消息 */
        private boolean isGroup;

        /** 群组ID */
        private String groupId;

        /** 群组名称 */
        private String groupName;

        // Getter and Setter methods
        public String getMessageId() { return messageId; }
        public void setMessageId(String messageId) { this.messageId = messageId; }

        public String getChannelId() { return channelId; }
        public void setChannelId(String channelId) { this.channelId = channelId; }

        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }

        public String getUserName() { return userName; }
        public void setUserName(String userName) { this.userName = userName; }

        public String getText() { return text; }
        public void setText(String text) { this.text = text; }

        public String getThreadId() { return threadId; }
        public void setThreadId(String threadId) { this.threadId = threadId; }

        public String getReplyToId() { return replyToId; }
        public void setReplyToId(String replyToId) { this.replyToId = replyToId; }

        public List<Attachment> getAttachments() { return attachments; }
        public void setAttachments(List<Attachment> attachments) { this.attachments = attachments; }

        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

        public boolean isGroup() { return isGroup; }
        public void setGroup(boolean group) { isGroup = group; }

        public String getGroupId() { return groupId; }
        public void setGroupId(String groupId) { this.groupId = groupId; }

        public String getGroupName() { return groupName; }
        public void setGroupName(String groupName) { this.groupName = groupName; }

        /**
         * 附件数据结构
         */
        public static class Attachment {
            /** 附件名称 */
            private String name;

            /** 附件类型 (image, video, audio, file) */
            private String type;

            /** 附件URL */
            private String url;

            /** 附件数据 */
            private byte[] data;

            // Getter and Setter methods
            public String getName() { return name; }
            public void setName(String name) { this.name = name; }

            public String getType() { return type; }
            public void setType(String type) { this.type = type; }

            public String getUrl() { return url; }
            public void setUrl(String url) { this.url = url; }

            public byte[] getData() { return data; }
            public void setData(byte[] data) { this.data = data; }
        }
    }
}