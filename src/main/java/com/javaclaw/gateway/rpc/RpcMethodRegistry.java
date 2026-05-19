package com.javaclaw.gateway.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * RPC方法注册表 - 管理所有可用的RPC方法
 *
 * 功能说明:
 * 1. 注册和存储RPC方法处理器
 * 2. 根据方法名查找并执行对应处理器
 * 3. 构建符合JSON-RPC 2.0规范的响应
 *
 * JSON-RPC 2.0规范:
 * - 请求必须包含: jsonrpc = "2.0", method
 * - 请求可选包含: params, id
 * - 响应必须包含: jsonrpc = "2.0", id
 * - 响应可选包含: result (成功) 或 error (失败)
 *
 * 内置方法:
 * - ping: 心跳检测，返回pong和时间戳
 * - version: 返回服务版本信息
 * - health: 健康检查，返回服务状态
 *
 * 错误码规范:
 * - -32600: Invalid Request - 请求格式无效
 * - -32601: Method not found - 方法不存在
 * - -32602: Invalid params - 参数无效
 * - -32603: Internal error - 内部错误
 * - -32000 ~ -32099: 服务器自定义错误
 */
@Component
public class RpcMethodRegistry {

    private static final Logger log = LoggerFactory.getLogger(RpcMethodRegistry.class);

    /** 存储方法名到处理器的映射 */
    private final Map<String, Function<JsonNode, JsonNode>> methods = new ConcurrentHashMap<>();

    /** JSON对象映射器 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RpcMethodRegistry() {
        registerBuiltinMethods();
    }

    /**
     * 注册内置的RPC方法
     */
    private void registerBuiltinMethods() {
        registerMethod("ping", params -> {
            ObjectNode result = objectMapper.createObjectNode();
            result.put("message", "pong");
            result.put("timestamp", System.currentTimeMillis());
            return result;
        });

        registerMethod("version", params -> {
            ObjectNode result = objectMapper.createObjectNode();
            result.put("version", "1.0.0-SNAPSHOT");
            result.put("name", "JavaClaw");
            return result;
        });

        registerMethod("health", params -> {
            ObjectNode result = objectMapper.createObjectNode();
            result.put("status", "healthy");
            result.put("timestamp", System.currentTimeMillis());
            return result;
        });
    }

    /**
     * 注册新的RPC方法
     */
    public void registerMethod(String name, Function<JsonNode, JsonNode> handler) {
        methods.put(name, handler);
        log.info("已注册RPC方法: {}", name);
    }

    /**
     * 执行RPC方法
     */
    public String execute(String methodName, JsonNode params) {
        Function<JsonNode, JsonNode> handler = methods.get(methodName);

        if (handler == null) {
            return createErrorResponse(null, -32601, "方法不存在: " + methodName);
        }

        try {
            JsonNode result = handler.apply(params);
            return createSuccessResponse(null, result);
        } catch (Exception e) {
            log.error("执行方法时发生错误: {}", methodName, e);
            return createErrorResponse(null, -32000, e.getMessage());
        }
    }

    /**
     * 创建成功的JSON-RPC响应
     */
    private String createSuccessResponse(String id, JsonNode result) {
        try {
            ObjectNode response = objectMapper.createObjectNode();
            response.put("jsonrpc", "2.0");

            if (id != null) {
                response.put("id", id);
            }

            response.set("result", result);

            return objectMapper.writeValueAsString(response);
        } catch (Exception e) {
            return createErrorResponse(id, -32000, "JSON序列化错误");
        }
    }

    /**
     * 创建错误的JSON-RPC响应
     */
    private String createErrorResponse(String id, int code, String message) {
        try {
            ObjectNode response = objectMapper.createObjectNode();
            response.put("jsonrpc", "2.0");

            if (id != null) {
                response.put("id", id);
            }

            ObjectNode error = objectMapper.createObjectNode();
            error.put("code", code);
            error.put("message", message);
            response.set("error", error);

            return objectMapper.writeValueAsString(response);
        } catch (Exception e) {
            return "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32000,\"message\":\"内部错误\"}}";
        }
    }

    /**
     * 获取当前已注册的方法数量
     */
    public int getMethodCount() {
        return methods.size();
    }
}
