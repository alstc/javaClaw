package com.javaclaw.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 记忆存储 - 语义记忆的持久化存储
 *
 * 功能说明:
 * 1. 存储对话记忆到SQLite数据库
 * 2. 支持按会话查询记忆
 * 3. 提供记忆搜索功能
 *
 * 数据库表结构:
 * - memory_entries: 记忆条目表
 * - sessions: 会话表
 *
 * 设计考虑:
 * - 使用向量嵌入支持语义搜索（未来扩展）
 * - 按会话隔离记忆，保证隐私
 * - 支持标签分类
 *
 * 未来功能:
 * - 向量搜索: 使用嵌入向量进行语义相似度搜索
 * - 记忆过期: 自动清理旧记忆
 * - 记忆摘要: 自动生成对话摘要
 */
@Component
public class MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(MemoryStore.class);

    /** JDBC模板，用于执行SQL操作 */
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造函数
     *
     * @param jdbcTemplate Spring注入的JDBC模板
     */
    public MemoryStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 初始化存储
     *
     * 创建必要的数据库表
     */
    @PostConstruct
    public void init() {
        createTables();
    }

    /**
     * 创建数据库表
     *
     * 如果表不存在则创建
     */
    private void createTables() {
        // 记忆条目表
        String createMemoryTable = """
            CREATE TABLE IF NOT EXISTS memory_entries (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                content TEXT NOT NULL,
                embedding BLOB,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                tags TEXT,
                FOREIGN KEY (session_id) REFERENCES sessions(session_id)
            )
            """;

        // 会话表
        String createSessionsTable = """
            CREATE TABLE IF NOT EXISTS sessions (
                session_id TEXT PRIMARY KEY,
                channel_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                created_at TEXT NOT NULL,
                last_active_at TEXT NOT NULL
            )
            """;

        // 执行建表SQL
        jdbcTemplate.execute(createSessionsTable);
        jdbcTemplate.execute(createMemoryTable);

        log.info("记忆存储表初始化完成");
    }

    /**
     * 存储记忆条目
     *
     * @param entry 记忆条目
     */
    public void storeEntry(MemoryEntry entry) {
        String sql = """
            INSERT INTO memory_entries
            (id, session_id, content, embedding, created_at, updated_at, tags)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

        jdbcTemplate.update(sql,
            entry.getId(),
            entry.getSessionId(),
            entry.getContent(),
            entry.getEmbedding(),
            entry.getCreatedAt().toString(),
            entry.getUpdatedAt().toString(),
            String.join(",", entry.getTags())
        );

        log.debug("已存储记忆条目: {}", entry.getId());
    }

    /**
     * 搜索记忆
     *
     * 当前实现: 按时间倒序返回指定会话的记忆
     * 未来扩展: 向量相似度搜索
     *
     * @param sessionId 会话ID
     * @param query 搜索查询（未来用于向量搜索）
     * @param limit 返回数量限制
     * @return 记忆条目列表
     */
    public List<MemoryEntry> search(String sessionId, String query, int limit) {
        String sql = """
            SELECT * FROM memory_entries
            WHERE session_id = ?
            ORDER BY created_at DESC
            LIMIT ?
            """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            MemoryEntry entry = new MemoryEntry();
            entry.setId(rs.getString("id"));
            entry.setSessionId(rs.getString("session_id"));
            entry.setContent(rs.getString("content"));
            entry.setEmbedding(rs.getBytes("embedding"));
            entry.setCreatedAt(LocalDateTime.parse(rs.getString("created_at")));
            entry.setUpdatedAt(LocalDateTime.parse(rs.getString("updated_at")));

            // 解析标签
            String tags = rs.getString("tags");
            entry.setTags(tags != null && !tags.isEmpty()
                ? List.of(tags.split(","))
                : List.of());

            return entry;
        }, sessionId, limit);
    }

    /**
     * 删除记忆条目
     *
     * @param entryId 记忆条目ID
     */
    public void deleteEntry(String entryId) {
        jdbcTemplate.update("DELETE FROM memory_entries WHERE id = ?", entryId);
        log.debug("已删除记忆条目: {}", entryId);
    }

    /**
     * 记忆条目数据类
     *
     * 代表一条记忆记录
     */
    public static class MemoryEntry {
        /** 记忆唯一ID */
        private String id = UUID.randomUUID().toString();

        /** 所属会话ID */
        private String sessionId;

        /** 记忆内容 */
        private String content;

        /** 向量嵌入数据（用于语义搜索） */
        private byte[] embedding;

        /** 创建时间 */
        private LocalDateTime createdAt = LocalDateTime.now();

        /** 更新时间 */
        private LocalDateTime updatedAt = LocalDateTime.now();

        /** 标签列表 */
        private List<String> tags = new ArrayList<>();

        // Getter and Setter methods
        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }

        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }

        public byte[] getEmbedding() { return embedding; }
        public void setEmbedding(byte[] embedding) { this.embedding = embedding; }

        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

        public LocalDateTime getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

        public List<String> getTags() { return tags; }
        public void setTags(List<String> tags) { this.tags = tags; }
    }
}