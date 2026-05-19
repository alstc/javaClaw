package com.javaclaw.sessions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话管理器 - 管理用户与AI助手之间的对话会话
 *
 * 功能说明:
 * 1. 创建和存储用户会话
 * 2. 追踪会话状态和活跃时间
 * 3. 支持按通道和用户ID查找会话
 * 4. 管理会话元数据
 *
 * 会话数据结构:
 * - sessionId: 全局唯一标识符
 * - channelId: 消息通道ID (如telegram, discord)
 * - userId: 用户在通道中的标识
 * - createdAt: 会话创建时间
 * - lastActiveAt: 最后活跃时间
 * - metadata: 自定义元数据
 * - currentAgentId: 当前使用的Agent ID
 * - workspace: 工作空间目录
 *
 * 线程安全:
 * 使用ConcurrentHashMap确保多线程环境下的并发安全
 */
@Component
public class SessionManager {

    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);

    /** 存储 sessionId -> Session 的映射 */
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    /** 存储 channelId:userId -> sessionId 的反向索引 */
    private final Map<String, String> channelToSession = new ConcurrentHashMap<>();

    /**
     * 创建新会话
     *
     * 当用户首次与AI助手交互时调用
     * 会创建唯一的sessionId并初始化会话数据
     */
    public Session createSession(String channelId, String userId) {
        String sessionId = UUID.randomUUID().toString();

        Session session = new Session();
        session.setSessionId(sessionId);
        session.setChannelId(channelId);
        session.setUserId(userId);
        session.setCreatedAt(LocalDateTime.now());
        session.setLastActiveAt(LocalDateTime.now());

        sessions.put(sessionId, session);
        channelToSession.put(channelId + ":" + userId, sessionId);

        log.info("创建新会话 {} for user {} on channel {}", sessionId, userId, channelId);
        return session;
    }

    /**
     * 通过会话ID获取会话
     */
    public Session getSession(String sessionId) {
        Session session = sessions.get(sessionId);
        if (session != null) {
            session.setLastActiveAt(LocalDateTime.now());
        }
        return session;
    }

    /**
     * 通过通道ID和用户ID获取会话
     */
    public Session getSessionByChannel(String channelId, String userId) {
        String sessionId = channelToSession.get(channelId + ":" + userId);
        if (sessionId != null) {
            return getSession(sessionId);
        }
        return null;
    }

    /**
     * 更新会话元数据
     */
    public void updateSession(String sessionId, Map<String, Object> updates) {
        Session session = sessions.get(sessionId);
        if (session != null) {
            if (updates.containsKey("metadata")) {
                session.setMetadata((Map<String, Object>) updates.get("metadata"));
            }
            session.setLastActiveAt(LocalDateTime.now());
        }
    }

    /**
     * 关闭并删除会话
     */
    public void closeSession(String sessionId) {
        Session session = sessions.remove(sessionId);
        if (session != null) {
            channelToSession.remove(session.getChannelId() + ":" + session.getUserId());
            log.info("已关闭会话 {}", sessionId);
        }
    }

    /**
     * 获取当前活跃会话数量
     */
    public int getActiveSessionCount() {
        return sessions.size();
    }

    /**
     * 会话数据结构
     */
    public static class Session {
        /** 全局唯一会话标识符 */
        private String sessionId;

        /** 消息通道ID (如telegram, discord, webchat) */
        private String channelId;

        /** 用户在通道中的唯一标识 */
        private String userId;

        /** 会话创建时间 */
        private LocalDateTime createdAt;

        /** 最后一次活跃时间 */
        private LocalDateTime lastActiveAt;

        /** 自定义元数据 */
        private Map<String, Object> metadata = new ConcurrentHashMap<>();

        /** 当前使用的Agent ID */
        private String currentAgentId;

        /** 会话关联的工作空间目录 */
        private String workspace;

        public Session() {
        }

        public String getSessionId() {
            return sessionId;
        }

        public void setSessionId(String sessionId) {
            this.sessionId = sessionId;
        }

        public String getChannelId() {
            return channelId;
        }

        public void setChannelId(String channelId) {
            this.channelId = channelId;
        }

        public String getUserId() {
            return userId;
        }

        public void setUserId(String userId) {
            this.userId = userId;
        }

        public LocalDateTime getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(LocalDateTime createdAt) {
            this.createdAt = createdAt;
        }

        public LocalDateTime getLastActiveAt() {
            return lastActiveAt;
        }

        public void setLastActiveAt(LocalDateTime lastActiveAt) {
            this.lastActiveAt = lastActiveAt;
        }

        public Map<String, Object> getMetadata() {
            return metadata;
        }

        public void setMetadata(Map<String, Object> metadata) {
            this.metadata = metadata;
        }

        public String getCurrentAgentId() {
            return currentAgentId;
        }

        public void setCurrentAgentId(String currentAgentId) {
            this.currentAgentId = currentAgentId;
        }

        public String getWorkspace() {
            return workspace;
        }

        public void setWorkspace(String workspace) {
            this.workspace = workspace;
        }
    }
}
