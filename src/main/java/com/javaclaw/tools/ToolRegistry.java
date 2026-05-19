package com.javaclaw.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具注册表 - 管理所有可用的Agent工具
 * 
 * 功能说明:
 * 1. 注册和发现工具
 * 2. 执行工具调用
 * 3. 提供工具元数据
 * 
 * 内置工具:
 * - bash: 执行Shell命令
 * - file_read: 读取文件
 * - file_write: 写入文件
 * 
 * 扩展方式:
 * 1. 实现 ToolHandler 接口
 * 2. 使用 @Component 注解让Spring自动注册
 * 3. 或者手动调用registerTool()
 */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    /** 工具注册表 */
    private final Map<String, ToolEntry> tools = new ConcurrentHashMap<>();

    /**
     * 初始化 - 注册内置工具
     */
    @PostConstruct
    public void init() {
        // 注册内置工具
        registerBuiltinTools();
        log.info("工具注册表初始化完成，共 {} 个工具", tools.size());
    }

    /**
     * 注册内置工具
     */
    private void registerBuiltinTools() {
        // Bash 工具
        registerTool(ToolEntry.builder()
                .name("bash")
                .description("在终端执行Shell命令。谨慎使用，可能有安全风险")
                .parameters("{\"command\": \"string: 要执行的命令\"}")
                .handler(new BashToolHandler())
                .build());

        // 文件读取工具
        registerTool(ToolEntry.builder()
                .name("file_read")
                .description("读取文件内容")
                .parameters("{\"path\": \"string: 文件路径\"}")
                .handler(new FileReadToolHandler())
                .build());

        // 文件写入工具
        registerTool(ToolEntry.builder()
                .name("file_write")
                .description("写入内容到文件")
                .parameters("{\"path\": \"string: 文件路径\", \"content\": \"string: 文件内容\"}")
                .handler(new FileWriteToolHandler())
                .build());

        // Web搜索工具（预留）
        registerTool(ToolEntry.builder()
                .name("web_search")
                .description("搜索互联网获取信息")
                .parameters("{\"query\": \"string: 搜索关键词\"}")
                .handler((args) -> "Web搜索功能开发中...")
                .build());
    }

    /**
     * 注册工具
     */
    public void registerTool(ToolEntry entry) {
        tools.put(entry.getName(), entry);
        log.info("注册工具: {}", entry.getName());
    }

    /**
     * 获取工具
     */
    public Optional<ToolEntry> getTool(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    /**
     * 获取所有工具
     */
    public List<ToolEntry> getAllTools() {
        return new ArrayList<>(tools.values());
    }

    /**
     * 执行工具
     */
    public ToolExecutionResult execute(String toolName, Map<String, Object> arguments) {
        log.info("执行工具: {} with参数: {}", toolName, arguments);

        ToolEntry entry = tools.get(toolName);
        if (entry == null) {
            return ToolExecutionResult.error("未知工具: " + toolName);
        }

        try {
            Object result = entry.getHandler().execute(arguments);
            return ToolExecutionResult.success(toolName, result != null ? result.toString() : "执行成功");
        } catch (Exception e) {
            log.error("工具执行失败: {}", toolName, e);
            return ToolExecutionResult.error("工具执行失败: " + e.getMessage());
        }
    }

    /**
     * 检查工具是否存在
     */
    public boolean hasTool(String name) {
        return tools.containsKey(name);
    }

    /**
     * 获取工具列表（名称）
     */
    public Set<String> getToolNames() {
        return tools.keySet();
    }

    /**
     * 工具条目
     */
    public static class ToolEntry {
        /** 工具名称 */
        private String name;

        /** 工具描述 */
        private String description;

        /** 参数描述（JSON格式） */
        private String parameters;

        /** 工具处理器 */
        private ToolHandler handler;

        public ToolEntry() {
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getParameters() {
            return parameters;
        }

        public void setParameters(String parameters) {
            this.parameters = parameters;
        }

        public ToolHandler getHandler() {
            return handler;
        }

        public void setHandler(ToolHandler handler) {
            this.handler = handler;
        }

        public static ToolEntryBuilder builder() {
            return new ToolEntryBuilder();
        }

        public static class ToolEntryBuilder {
            private String name;
            private String description;
            private String parameters;
            private ToolHandler handler;

            public ToolEntryBuilder name(String name) {
                this.name = name;
                return this;
            }

            public ToolEntryBuilder description(String description) {
                this.description = description;
                return this;
            }

            public ToolEntryBuilder parameters(String parameters) {
                this.parameters = parameters;
                return this;
            }

            public ToolEntryBuilder handler(ToolHandler handler) {
                this.handler = handler;
                return this;
            }

            public ToolEntry build() {
                ToolEntry entry = new ToolEntry();
                entry.setName(name);
                entry.setDescription(description);
                entry.setParameters(parameters);
                entry.setHandler(handler);
                return entry;
            }
        }
    }

    /**
     * 工具处理器接口
     */
    @FunctionalInterface
    public interface ToolHandler {
        Object execute(Map<String, Object> args);
    }

    /**
     * 工具执行结果
     */
    public static class ToolExecutionResult {
        private final boolean success;
        private final String toolName;
        private final String result;
        private final String error;

        public ToolExecutionResult(boolean success, String toolName, String result, String error) {
            this.success = success;
            this.toolName = toolName;
            this.result = result;
            this.error = error;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getToolName() {
            return toolName;
        }

        public String getResult() {
            return result;
        }

        public String getError() {
            return error;
        }

        public static ToolExecutionResult success(String toolName, String result) {
            return new ToolExecutionResult(true, toolName, result, null);
        }

        public static ToolExecutionResult error(String error) {
            return new ToolExecutionResult(false, null, null, error);
        }
    }

    // ========== 内置工具处理器 ==========

    /**
     * Bash工具处理器
     */
    public static class BashToolHandler implements ToolHandler {
        @Override
        public Object execute(Map<String, Object> args) {
            String command = (String) args.get("command");
            if (command == null) {
                return "错误: command参数不能为空";
            }

            try {
                ProcessBuilder pb;
                if (System.getProperty("os.name").toLowerCase().contains("win")) {
                    pb = new ProcessBuilder("cmd.exe", "/c", command);
                } else {
                    pb = new ProcessBuilder("/bin/bash", "-c", command);
                }

                pb.redirectErrorStream(true);
                Process process = pb.start();

                StringBuilder output = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append(line).append("\n");
                    }
                }

                int exitCode = process.waitFor();
                if (exitCode != 0) {
                    return "命令执行失败，退出码: " + exitCode + "\n" + output;
                }
                return output.toString();

            } catch (Exception e) {
                return "错误: " + e.getMessage();
            }
        }
    }

    /**
     * 文件读取工具处理器
     */
    public static class FileReadToolHandler implements ToolHandler {
        @Override
        public Object execute(Map<String, Object> args) {
            String path = (String) args.get("path");
            if (path == null) {
                return "错误: path参数不能为空";
            }

            try {
                Path filePath = Paths.get(path).normalize();
                return Files.readString(filePath);
            } catch (IOException e) {
                return "错误: " + e.getMessage();
            }
        }
    }

    /**
     * 文件写入工具处理器
     */
    public static class FileWriteToolHandler implements ToolHandler {
        @Override
        public Object execute(Map<String, Object> args) {
            String path = (String) args.get("path");
            String content = (String) args.get("content");

            if (path == null || content == null) {
                return "错误: path和content参数不能为空";
            }

            try {
                Path filePath = Paths.get(path);
                Files.writeString(filePath, content);
                return "文件写入成功";
            } catch (IOException e) {
                return "错误: " + e.getMessage();
            }
        }
    }
}
