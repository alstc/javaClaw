package com.javaclaw.gateway.http;

import com.javaclaw.sessions.SessionManager;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 健康检查控制器 - 提供系统健康状态的HTTP接口
 * 
 * 功能说明:
 * 1. /health - 详细健康状态
 * 2. /healthz - Kubernetes兼容的简单健康检查
 * 3. /ready - 服务就绪状态检查
 * 4. /readyz - Kubernetes兼容的简单就绪检查
 * 
 * 设计目的:
 * - /healthz /readyz: 极简响应，用于负载均衡器和Kubernetes存活/就绪探针
 * - /health /ready: 详细状态，包含更多诊断信息
 * 
 * Kubernetes探针说明:
 * - livenessProbe (存活探针): 检测应用是否存活，失败会重启容器
 * - readinessProbe (就绪探针): 检测应用是否就绪，失败会移除Pod流量
 */
@RestController
@RequestMapping("/")
public class HealthController {

    /** 会话管理器，用于获取活跃会话数量 */
    private final SessionManager sessionManager;

    public HealthController(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    /**
     * 详细健康检查端点
     * 
     * 返回服务健康状况的详细信息
     * 
     * @return 包含status、service、timestamp的Map
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
            "status", "healthy",              // 健康状态 healthy/degraded/unhealthy
            "service", "JavaClaw",            // 服务名称
            "timestamp", System.currentTimeMillis()  // 检查时间戳
        ));
    }

    /**
     * 简单健康检查端点(Kubernetes兼容)
     * 
     * 仅返回"OK"字符串，用于livenessProbe
     * 响应要尽可能轻量，避免复杂检查
     * 
     * @return "OK"字符串
     */
    @GetMapping("/healthz")
    public ResponseEntity<String> healthz() {
        return ResponseEntity.ok("OK");
    }

    /**
     * 就绪检查端点
     * 
     * 检测服务是否准备好接收流量
     * 可以包含依赖检查（如数据库连接、外部服务等）
     * 
     * @return 包含status、activeSessions、timestamp的Map
     */
    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> ready() {
        return ResponseEntity.ok(Map.of(
            "status", "ready",                              // 就绪状态 ready/not_ready
            "activeSessions", sessionManager.getActiveSessionCount(),  // 当前活跃会话数
            "timestamp", System.currentTimeMillis()         // 检查时间戳
        ));
    }

    /**
     * 简单就绪检查端点(Kubernetes兼容)
     * 
     * 仅返回"OK"字符串，用于readinessProbe
     * 
     * @return "OK"字符串
     */
    @GetMapping("/readyz")
    public ResponseEntity<String> readyz() {
        return ResponseEntity.ok("OK");
    }
}
