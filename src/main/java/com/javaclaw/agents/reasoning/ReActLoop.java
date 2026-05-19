package com.javaclaw.agents.reasoning;

import com.javaclaw.agents.Message;
import com.javaclaw.agents.ToolResult;
import com.javaclaw.agents.model.ChatResponse;
import com.javaclaw.tools.ToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ReAct (Reasoning + Acting) 工具调用循环实现
 *
 * ReAct 是一种结合推理和行动的Agent架构，让模型能够:
 * 1. 思考问题 (Thought)
 * 2. 执行行动 (Action)
 * 3. 观察结果 (Observation)
 * 4. 循环直到得到最终答案
 *
 * 流程:
 * 1. 用户输入 -> 构建初始提示
 * 2. 模型生成 Thought + Action
 * 3. 执行工具，收集Observation
 * 4. Observation 加入上下文
 * 5. 重复步骤 2-4，直到Action = finish
 * 6. 返回最终答案
 *
 * 工具调用格式 (模型输出):
 * Thought: 我需要...
 * Action: tool_name
 * Action Input: {"param": "value"}
 * Observation: 工具返回结果
 * ...
 * Thought: 现在我知道答案了
 * Action: finish
 * Action Input: 最终答案
 */
@Component
public class ReActLoop {

    private static final Logger log = LoggerFactory.getLogger(ReActLoop.class);

    /** 最大迭代次数，防止无限循环 */
    private static final int MAX_ITERATIONS = 10;

    /** 工具注册 */
    private final ToolRegistry toolRegistry;

    /** 系统提示模板 */
    private String systemPromptTemplate = """
        你是一个智能助手，可以使用工具来完成任务
        可用工具:
        {tool_schemas}

        使用格式:
        在每个回复中，你必须包含以下格式之一:

        1. 需要调用工具时:
        Thought: <你的思考过程>
        Action: <工具名称>
        Action Input: <JSON格式的工具参数>

        2. 需要继续获取更多信息时:
        Thought: <你的思考过程>
        Action: continue
        Action Input: <你需要模型继续思考的内容>

        3. 完成
        Thought: <你的思考过程>
        Action: finish
        Action Input: <最终答案>

        重要:
        - 每个Action后都会收到对应的Observation
        - 请基于Observation做出下一步判断
        - 不要重复相同的Action
        """;

    public ReActLoop(ToolRegistry toolRegistry) {
        this.toolRegistry = toolRegistry;
    }

    /**
     * 执行 ReAct 循环
     *
     * @param messages 对话消息列表
     * @param model 模型标识符
     * @param modelCaller 模型调用器
     * @return 执行结果
     */
    public ReActResult execute(List<Message> messages, String model,
                               ModelCaller modelCaller) {
        log.info("开始ReAct执行，初始消息数: {}", messages.size());

        // 构建工具模式描述
        String toolSchemas = buildToolSchemas();
        String systemPrompt = systemPromptTemplate.replace("{tool_schemas}", toolSchemas);

        // 构建初始消息列表
        List<Message> context = new ArrayList<>();
        Message systemMessage = new Message();
        systemMessage.setRole("system");
        systemMessage.setContent(systemPrompt);
        context.add(systemMessage);
        context.addAll(messages);

        // 迭代执行
        int iterations = 0;
        String lastObservation = null;

        while (iterations < MAX_ITERATIONS) {
            iterations++;
            log.info("ReAct 迭代 {}/{}", iterations, MAX_ITERATIONS);

            // 调用模型获取下一步行动
            ChatResponse response = modelCaller.call(context);

            if (!response.isSuccess()) {
                return ReActResult.error(response.getError());
            }

            String content = response.getContent();
            if (content == null || content.isEmpty()) {
                return ReActResult.error("模型返回为空");
            }

            log.debug("模型响应:\n{}", content);

            // 解析 Thought, Action, Action Input
            ParsedAction parsed = parseAction(content);

            if (parsed == null) {
                // 模型直接回复（没有工具调用），这是最终答案
                return ReActResult.success(content, iterations);
            }

            log.info("解析Action: {}，输入: {}", parsed.getAction(), parsed.getActionInput());

            // 检查是否是结束动作
            if ("finish".equalsIgnoreCase(parsed.getAction())) {
                return ReActResult.success(parsed.getActionInput(), iterations);
            }

            if ("continue".equalsIgnoreCase(parsed.getAction())) {
                // 模型想继续思考，添加观察并继续
                Message observationMsg = new Message();
                observationMsg.setRole("user");
                observationMsg.setContent("Observation: " + parsed.getActionInput());
                context.add(observationMsg);
                continue;
            }

            // 执行工具
            ToolResult toolResult = executeTool(parsed.getAction(), parsed.getActionInput());

            // 构建观察消息
            String observation = buildObservation(parsed.getAction(), toolResult);
            lastObservation = observation;

            Message observationMsg = new Message();
            observationMsg.setRole("user");
            observationMsg.setContent(observation);
            context.add(observationMsg);

            // 记录历史
            Message thoughtMsg = new Message();
            thoughtMsg.setRole("assistant");
            thoughtMsg.setContent(content);
            context.add(thoughtMsg);
        }

        // 达到最大迭代次数
        return ReActResult.error("达到最大迭代次数" + MAX_ITERATIONS + "，未能完成任务");
    }

    /**
     * 解析模型输出中的 Action
     */
    private ParsedAction parseAction(String content) {
        // 尝试匹配 Action 格式
        Pattern actionPattern = Pattern.compile(
            "^\\s*Action:\\s*(\\w+)\\s*\\n\\s*Action Input:\\s*(\\{[^}]+\\}|[^\\n]+)\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
        );

        Matcher matcher = actionPattern.matcher(content);

        if (matcher.find()) {
            String action = matcher.group(1).trim();
            String actionInput = matcher.group(2).trim();

            // 尝试解析 JSON
            if (actionInput.startsWith("{")) {
                try {
                    // JSON解析会在这里处理
                    actionInput = actionInput;
                } catch (Exception e) {
                    log.debug("Action Input 不是有效JSON: {}", actionInput);
                }
            }

            return new ParsedAction(action, actionInput);
        }

        // 检查是否包含finish
        Pattern finishPattern = Pattern.compile(
            "^\\s*Action:\\s*finish\\s*\\n\\s*Action Input:\\s*(.+)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
        );

        matcher = finishPattern.matcher(content);
        if (matcher.find()) {
            return new ParsedAction("finish", matcher.group(1).trim());
        }

        // 没有找到 Action，可能是直接回复
        return null;
    }

    /**
     * 执行工具
     */
    private ToolResult executeTool(String toolName, String actionInput) {
        log.info("执行工具: {}，输入: {}", toolName, actionInput);

        try {
            // 解析参数
            Map<String, Object> args = parseJsonArgs(actionInput);

            // 查找并执行工具
            Optional<ToolRegistry.ToolEntry> entry =
                toolRegistry.getTool(toolName);

            if (entry.isEmpty()) {
                return ToolResult.error("未知工具: " + toolName);
            }

            // 执行工具
            Object result = entry.get().getHandler().execute(args);

            return ToolResult.success(toolName, result != null ? result.toString() : "执行成功");

        } catch (Exception e) {
            log.error("工具执行失败: {}", toolName, e);
            return ToolResult.error("工具执行失败: " + e.getMessage());
        }
    }

    /**
     * 解析 JSON 格式的参数
     */
    private Map<String, Object> parseJsonArgs(String jsonStr) {
        Map<String, Object> args = new HashMap<>();

        jsonStr = jsonStr.trim();

        if (!jsonStr.startsWith("{")) {
            // 非JSON格式，尝试简单解析
            return args;
        }

        try {
            // 简单JSON解析（避免引入额外依赖）
            jsonStr = jsonStr.substring(1, jsonStr.length() - 1);

            // 分割键值对
            String[] pairs = jsonStr.split(",");
            for (String pair : pairs) {
                String[] kv = pair.split(":", 2);
                if (kv.length == 2) {
                    String key = kv[0].trim().replace("\"", "");
                    String value = kv[1].trim().replace("\"", "");
                    args.put(key, value);
                }
            }
        } catch (Exception e) {
            log.debug("JSON解析失败: {}", jsonStr, e);
        }

        return args;
    }

    /**
     * 构建工具模式描述
     */
    private String buildToolSchemas() {
        StringBuilder sb = new StringBuilder();

        for (ToolRegistry.ToolEntry entry : toolRegistry.getAllTools()) {
            sb.append("- ").append(entry.getName());
            if (entry.getDescription() != null && !entry.getDescription().isEmpty()) {
                sb.append(": ").append(entry.getDescription());
            }
            sb.append("\n");

            if (entry.getParameters() != null && !entry.getParameters().isEmpty()) {
                sb.append("  参数: ");
                sb.append(entry.getParameters());
                sb.append("\n");
            }
        }

        return sb.toString();
    }

    /**
     * 构建观察消息
     */
    private String buildObservation(String action, ToolResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("Observation: ");

        if (result.isSuccess()) {
            sb.append(result.getResult());
        } else {
            sb.append("错误: ").append(result.getError());
        }

        return sb.toString();
    }

    // ========== 内部类 ==========

    /** 解析出的Action */
    private static class ParsedAction {
        private final String action;
        private final String actionInput;

        public ParsedAction(String action, String actionInput) {
            this.action = action;
            this.actionInput = actionInput;
        }

        public String getAction() {
            return action;
        }

        public String getActionInput() {
            return actionInput;
        }
    }

    /** 模型调用器接口 */
    @FunctionalInterface
    public interface ModelCaller {
        ChatResponse call(List<Message> messages);
    }

    /** ReAct 执行结果 */
    public static class ReActResult {
        private final boolean success;
        private final String content;
        private final int iterations;
        private final String error;

        public ReActResult(boolean success, String content, int iterations, String error) {
            this.success = success;
            this.content = content;
            this.iterations = iterations;
            this.error = error;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getContent() {
            return content;
        }

        public int getIterations() {
            return iterations;
        }

        public String getError() {
            return error;
        }

        public static ReActResult success(String content, int iterations) {
            return new ReActResult(true, content, iterations, null);
        }

        public static ReActResult error(String error) {
            return new ReActResult(false, null, 0, error);
        }
    }
}
