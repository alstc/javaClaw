package com.javaclaw.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaclaw.gateway.rpc.RpcMethodRegistry;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebSocket帧处理器 - 处理JSON-RPC协议的WebSocket消息
 * 
 * 功能说明:
 * 1. 接收客户端发送的WebSocket文本消息
 * 2. 解析JSON-RPC 2.0格式的请求
 * 3. 调用RPC方法注册表执行相应方法
 * 4. 返回JSON-RPC响应给客户端
 * 
 * JSON-RPC 2.0请求格式:
 * {
 *   "jsonrpc": "2.0",
 *   "method": "ping",
 *   "params": {...},
 *   "id": "1"
 * }
 * 
 * JSON-RPC 2.0响应格式:
 * {
 *   "jsonrpc": "2.0",
 *   "result": {...},
 *   "id": "1"
 * }
 * 
 * 错误响应格式:
 * {
 *   "jsonrpc": "2.0",
 *   "error": {"code": -32600, "message": "Invalid Request"},
 *   "id": "1"
 * }
 * 
 * @see RpcMethodRegistry RPC方法注册
 */
public class WebSocketFrameHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {

    private static final Logger log = LoggerFactory.getLogger(WebSocketFrameHandler.class);

    /** RPC方法注册表，用于执行客户端请求的方法 */
    private final RpcMethodRegistry rpcMethodRegistry;

    /** JSON对象映射器，用于解析和构建JSON */
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WebSocketFrameHandler(RpcMethodRegistry rpcMethodRegistry) {
        this.rpcMethodRegistry = rpcMethodRegistry;
    }

    /**
     * 处理接收到的WebSocket文本帧
     * 
     * @param ctx 通道处理器上下文
     * @param frame 接收到的WebSocket文本帧
     */
    @Override
    protected void channelRead0(ChannelHandlerContext ctx, TextWebSocketFrame frame) {
        // 获取帧中的文本内容（JSON-RPC请求）
        String payload = frame.text();
        log.debug("收到WebSocket消息: {}", payload);

        try {
            // 解析JSON请求
            JsonNode request = objectMapper.readTree(payload);

            // 提取JSON-RPC请求的各个字段
            // method: 要调用的方法名（必需）
            String method = request.has("method") ? request.get("method").asText() : null;
            // params: 方法参数（可选）
            JsonNode params = request.has("params") ? request.get("params") : null;
            // id: 请求标识符，用于匹配响应（可选，但有请求通常有id）
            String id = request.has("id") ? request.get("id").asText() : null;

            // 验证method字段是否存在
            if (method == null) {
                sendError(ctx, id, "Method字段是必需的");
                return;
            }

            // 调用RPC方法注册表执行方法
            String response = rpcMethodRegistry.execute(method, params);

            // 如果请求包含id，则需要返回响应
            // JSON-RPC 2.0中，通知请求（无id）不需要响应
            if (id != null) {
                ctx.channel().writeAndFlush(new TextWebSocketFrame(response));
            }
        } catch (Exception e) {
            // 处理JSON解析错误或其他异常
            log.error("处理WebSocket消息时发生错误", e);
            sendError(ctx, null, e.getMessage());
        }
    }

    /**
     * 发送错误响应给客户端
     * 
     * @param ctx 通道处理器上下文
     * @param id 请求标识
     * @param message 错误消息
     */
    private void sendError(ChannelHandlerContext ctx, String id, String message) {
        try {
            // 构建JSON-RPC错误响应
            // 错误码说明:
            // -32000 -32099: 服务器端错误（自定义）
            // -32600: Invalid Request - 请求格式无效
            // -32601: Method not found - 方法不存在
            // -32602: Invalid params - 参数无效
            // -32603: Internal error - 内部错误
            String error = String.format(
                "{\"jsonrpc\":\"2.0\",\"id\":%s,\"error\":{\"code\":-32000,\"message\":\"%s\"}}",
                id != null ? "\"" + id + "\"" : "null",  // id为null时不包含id字段
                message
            );
            ctx.channel().writeAndFlush(new TextWebSocketFrame(error));
        } catch (Exception e) {
            log.error("发送错误响应失败", e);
        }
    }

    /**
     * 处理通道异常
     * 
     * 当通道发生异常时调用，通常是IO错误或处理器内部错误
     * 默认行为是关闭通道
     * 
     * @param ctx 通道处理器上下文
     * @param cause 异常原因
     */
    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("WebSocket通道异常", cause);
        // 关闭通道连接
        ctx.close();
    }
}