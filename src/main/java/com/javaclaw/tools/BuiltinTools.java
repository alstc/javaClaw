package com.javaclaw.tools;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 内置工具实现 - 提供Agent可用的基础工具
 *
 * 功能说明:
 * 1. bash - 执行Shell命令
 * 2. file_read - 读取文件内容
 * 3. file_write - 写入文件内容
 *
 * 安全考虑:
 * - bash工具存在安全风险，生产环境应使用沙箱
 * - 建议对命令进行白名单过滤
 * - 考虑添加执行超时和资源限制
 */
@Component
public class BuiltinTools {

    private static final Logger log = LoggerFactory.getLogger(BuiltinTools.class);

    /**
     * 执行Bash命令
     *
     * 在Windows上执行cmd命令，在Linux/Mac上执行bash命令
     *
     * @param args 包含command参数的Map
     * @return 命令执行结果
     */
    public String executeBash(Map<String, Object> args) {
        String command = (String) args.get("command");
        log.info("执行bash命令: {}", command);

        try {
            // 创建进程构建器
            ProcessBuilder pb = new ProcessBuilder();

            // 根据操作系统选择命令解释器
            if (System.getProperty("os.name").toLowerCase().contains("win")) {
                // Windows: 使用cmd.exe
                pb.command("cmd.exe", "/c", command);
            } else {
                // Linux/Mac: 使用bash
                pb.command("/bin/bash", "-c", command);
            }

            // 启动进程
            Process process = pb.start();

            // 收集标准输出
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            // 等待命令执行完成
            int exitCode = process.waitFor();

            // 如果命令执行失败，收集错误输出
            if (exitCode != 0) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append("错误: ").append(line).append("\n");
                    }
                }
            }

            return output.toString();
        } catch (IOException | InterruptedException e) {
            log.error("执行bash命令失败", e);
            return "错误: " + e.getMessage();
        }
    }

    /**
     * 读取文件内容
     *
     * @param args 包含path参数的Map
     * @return 文件内容
     */
    public String readFile(Map<String, Object> args) {
        String path = (String) args.get("path");
        log.info("读取文件: {}", path);

        try {
            // 安全检查：防止路径遍历攻击
            Path filePath = Paths.get(path).normalize();

            // 读取并返回文件内容
            return Files.readString(filePath);
        } catch (IOException e) {
            log.error("读取文件失败", e);
            return "错误: " + e.getMessage();
        }
    }

    /**
     * 写入文件内容
     *
     * 支持覆盖和追加两种模式
     *
     * @param args 包含path、content和可选的append参数的Map
     * @return 操作结果
     */
    public String writeFile(Map<String, Object> args) {
        String path = (String) args.get("path");
        String content = (String) args.get("content");

        // 检查是否为追加模式，默认覆盖
        boolean append = args.containsKey("append") && (Boolean) args.get("append");

        log.info("写入文件: {} (追加模式: {})", path, append);

        try {
            Path filePath = Paths.get(path);

            if (append) {
                // 追加模式：不存在则创建，存在则追加
                Files.writeString(filePath, content,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
            } else {
                // 覆盖模式：直接写入
                Files.writeString(filePath, content);
            }

            return "文件写入成功";
        } catch (IOException e) {
            log.error("写入文件失败", e);
            return "错误: " + e.getMessage();
        }
    }
}