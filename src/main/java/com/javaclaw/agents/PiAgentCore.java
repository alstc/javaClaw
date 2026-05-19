package com.javaclaw.agents;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.javaclaw.agents.reasoning.ReActLoop;
import com.javaclaw.config.ConfigLoader;
import com.javaclaw.sessions.SessionManager;
import com.javaclaw.tools.ToolRegistry;

/**
 * Pi Agent 核心 - AI代理运行时实现
 *
 * 功能说明:
 * 1. 处理用户消息并生成AI响应
 * 2. 管理工具调用流程（ReAct循环）
 * 3. 支持多模型路由
 * 4. 异步处理请求
 *
 * 处理流程:
 * 1. 接收AgentRequest请求
 * 2. 解析会话信息，确定使用的模型
 * 3. 启动ReAct循环执行
 * 4. 返回AgentResponse响应
 */
@Component
public class PiAgentCore {

    private static final Logger log = LoggerFactory.getLogger(PiAgentCore.class);

    /** 模型路由器，负责调用LLM */
    private final ModelRouter modelRouter;

    /** 工具注册表，管理可用工具 */
    private final ToolRegistry toolRegistry;

    /** ReAct循环执行器 */
    private final ReActLoop reactLoop;

    /** 配置加载器 */
    private final ConfigLoader configLoader;

    /** 会话管理器 */
    private final SessionManager sessionManager;

    public PiAgentCore(ModelRouter modelRouter, ToolRegistry toolRegistry,
                        ReActLoop reactLoop, ConfigLoader configLoader,
                        SessionManager sessionManager) {
        this.modelRouter = modelRouter;
        this.toolRegistry = toolRegistry;
        this.reactLoop = reactLoop;
        this.configLoader = configLoader;
        this.sessionManager = sessionManager;
    }

    /**
     * 运行Agent处理请求
     *
     * 异步执行，支持高并发
     */
    public CompletableFuture<AgentResponse> run(AgentRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String sessionId = request.getSessionId();
                String model = resolveModel(request.getModel(), request.getChannelId(), request.getUserId());

                AgentResponse response = new AgentResponse();
                response.setMessageId(request.getMessageId());
                response.setSessionId(sessionId);

                log.info("Agent处理请求 - 模型: {}, 消息数: {}", model, request.getMessages().size());

                ReActLoop.ReActResult result = reactLoop.execute(
                        request.getMessages(),
                        model,
                        (messages) -> modelRouter.callModel(model, messages)
                );

                if (result.isSuccess()) {
                    response.setContent(result.getContent());
                    log.info("ReAct执行成功，迭代次数: {}", result.getIterations());
                } else {
                    response.setError(result.getError());
                    log.warn("ReAct执行失败: {}", result.getError());
                }

                return response;

            } catch (Exception e) {
                log.error("Agent执行失败", e);
                AgentResponse error = new AgentResponse();
                error.setError(e.getMessage());
                return error;
            }
        });
    }

    /**
     * 解析请求应该使用的模型
     *
     * 优先级:
     * 1. 请求中指定的模型
     * 2. 通道+用户配置映射的模型
     * 3. 默认模型
     */
    private String resolveModel(String requestedModel, String channelId, String userId) {
        if (requestedModel != null && !requestedModel.isEmpty()) {
            if (!requestedModel.contains("/")) {
                return "openai/" + requestedModel;
            }
            return requestedModel;
        }

        var agentConfig = configLoader.getConfig().getAgents();
        if (agentConfig != null && agentConfig.getMapping() != null) {
            String mappingKey = channelId + ":" + userId;
            if (agentConfig.getMapping().containsKey(mappingKey)) {
                return agentConfig.getMapping().get(mappingKey).getModel();
            }
        }

        if (agentConfig != null && agentConfig.getDefaultAgent() != null) {
            return agentConfig.getDefaultAgent().getModel();
        }

        return "openai/gpt-3.5-turbo";
    }
}
