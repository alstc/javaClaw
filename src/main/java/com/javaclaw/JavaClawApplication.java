package com.javaclaw;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

/**
 * JavaClaw - 自托管AI助手平台
 *
 * 架构说明: Hub-and-Spoke (中心辐射) 模型
 * - Gateway: 中央控制平面 (WebSocket/HTTP)
 * - Channels: 消息通道适配器 (Telegram, Discord 等)
 * - Agents: AI代理运行时，支持工具执行
 * - Plugins: 通过Java SPI实现的可扩展插件系统
 *
 * 技术栈:
 * - Spring Boot 3.2.5 - 核心框架
 * - Netty 4.1 - WebSocket服务器
 * - SQLite - 本地数据存储
 * - Java 21 - 运行时环境
 */
@SpringBootApplication
@ComponentScan(basePackages = "com.javaclaw")
public class JavaClawApplication {

    /**
     * 应用入口
     * 启动Spring Boot应用程序
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(JavaClawApplication.class, args);
    }
}