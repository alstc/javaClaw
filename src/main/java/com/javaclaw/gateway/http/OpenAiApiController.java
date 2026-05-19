package com.javaclaw.gateway.http;

import com.javaclaw.agents.PiAgentCore;
import com.javaclaw.agents.AgentRequest;
import com.javaclaw.agents.AgentResponse;
import com.javaclaw.sessions.SessionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * OpenAI兼容的HTTP API控制器
 * 
 * 功能说明:
 * 提供与OpenAI Chat Completions API兼容的接口
 * 使得现有的OpenAI客户端库和工具可以无缝对接
 * 
 * 端点: POST /v1/chat/completions
 * 
 * 兼容的OpenAI API格式:
 * 请求:
 * {
 *   "model": "gpt-4",
 *   "messages": [{"role": "user", "content": "Hello"}],
 *   "temperature": 0.7
 * }
 * 
 * 响应:
 * {
 *   "id": "chatcmpl-xxx",
 *   "object": "chat.completion",
 *   "model": "javaclaw-default",
 *   "choices": [{
 *     "message": {"role": "assistant", "content": "Hello!"},
 *     "finish_reason": "stop"
 *   }]
 * }
 */
@RestController
@RequestMapping("/v1")
public class OpenAiApiController {

    private static final Logger log = LoggerFactory.getLogger(OpenAiApiController.class);

    /** AI代理核心，负责处理对话请求 */
    private final PiAgentCore piAgentCore;

    /** 会话管理器 */
    private final SessionManager sessionManager;

    public OpenAiApiController(PiAgentCore piAgentCore, SessionManager sessionManager) {
        this.piAgentCore = piAgentCore;
        this.sessionManager = sessionManager;
    }

    /**
     * Chat Completions端点
     * 
     * 处理聊天完成请求，与OpenAI API格式兼容
     * 
     * @param request OpenAI格式的请求体
     * @return OpenAI格式的响应体
     */
    @PostMapping("/chat/completions")
    public CompletableFuture<ResponseEntity<Object>> chatCompletions(
            @RequestBody Map<String, Object> request) {

        return CompletableFuture.supplyAsync(() -> {
            try {
                // 构建Agent请求
                AgentRequest agentRequest = new AgentRequest();
                agentRequest.setSessionId("default");

                // 调用AI代理处理请求
                AgentResponse response = piAgentCore.run(agentRequest).get();

                // 处理错误响应
                if (response.getError() != null) {
                    return ResponseEntity.internalServerError()
                            .body(Map.of("error", response.getError()));
                }

                // 返回OpenAI兼容的响应格式
                return ResponseEntity.ok(Map.of(
                    // 唯一标识符，格式: chatcmpl-{时间戳}
                    "id", "chatcmpl-" + System.currentTimeMillis(),
                    // 对象类型
                    "object", "chat.completion",
                    // 创建时间（Unix时间戳，秒）
                    "created", System.currentTimeMillis() / 1000,
                    // 使用的模型
                    "model", "javaclaw-default",
                    // 对话选项，包含助手回复
                    "choices", List.of(Map.of(
                        "message", Map.of(
                            "role", "assistant",
                            "content", response.getContent()
                        ),
                        "finish_reason", "stop"  // 结束原因: stop/completed
                    )),
                    // token使用统计
                    "usage", Map.of(
                        "prompt_tokens", 0,     // 输入消耗的token
                        "completion_tokens", 0, // 输出消耗的token
                        "total_tokens", 0       // 总token
                    )
                ));
            } catch (Exception e) {
                // 处理异常
                log.error("处理聊天完成请求时发生错误", e);
                return ResponseEntity.internalServerError()
                        .body(Map.of("error", e.getMessage()));
            }
        });
    }
}
