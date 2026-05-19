# JavaClaw

一个用 Java 编写的自托管 AI 助手平台，基于 OpenClaw 架构设计。

## 核心特性

- **多渠道消息集成**：支持飞书、WebSocket、OpenAI 兼容 API
- **AI Agent 运行时**：内置 Pi RPC Agent 核心，支持工具执行
- **WebSocket JSON-RPC API**：实时双向通信
- **OpenAI 兼容 HTTP API**：标准聊天补全接口，支持流式输出 (SSE)
- **插件系统**：基于 Java SPI 的可扩展架构
- **本地优先存储**：SQLite 内存存储，支持上下文压缩
- **多模型路由**：支持 OpenAI、Anthropic Claude、Ollama 本地模型
- **ReAct 工具调用**：支持 Thought-Action-Observation 循环推理
- **上下文压缩**：基于规则和 LLM 的智能上下文管理

## 技术栈

| 组件 | 版本 | 说明 |
|------|------|------|
| Java | 21 | 虚拟线程支持高并发 |
| Spring Boot | 3.2.5 | 企业级框架 |
| Netty | 4.1.109.Final | 高性能 WebSocket 服务器 |
| SQLite | 3.45.3.0 | 轻量级嵌入式数据库 |
| Jackson | 2.16.2 | JSON 序列化 |

## 项目结构

```
src/
├── main/java/com/javaclaw/
│   ├── JavaClawApplication.java     # 应用入口
│   ├── config/                      # 配置加载
│   │   ├── ConfigLoader.java        # 配置文件加载器
│   │   ├── JacksonConfig.java       # Jackson 配置
│   │   └── ApplicationConfig.java   # 应用配置模型
│   ├── gateway/                     # 网关服务
│   │   ├── GatewayServer.java       # Netty WebSocket 服务器
│   │   ├── http/                    # HTTP 控制器
│   │   │   ├── ChatController.java # OpenAI 兼容聊天接口
│   │   │   ├── StreamChatController.java # 流式聊天接口
│   │   │   └── HealthController.java # 健康检查
│   │   └── rpc/                     # JSON-RPC 处理器
│   │       ├── RpcHandler.java      # RPC 方法路由
│   │       └── methods/             # RPC 方法实现
│   ├── agents/                      # AI Agent 核心
│   │   ├── ModelRouter.java         # 多模型路由
│   │   ├── provider/                # 模型提供者
│   │   │   ├── ModelProvider.java   # 提供者接口
│   │   │   ├── OpenAiProvider.java  # OpenAI 模型
│   │   │   ├── AnthropicProvider.java # Anthropic Claude 模型
│   │   │   └── OllamaProvider.java  # Ollama 本地模型
│   │   ├── ChatRequest.java         # 聊天请求
│   │   ├── ChatResponse.java        # 聊天响应
│   │   ├── Message.java             # 消息模型
│   │   └── ToolCall.java            # 工具调用
│   ├── memory/                      # 内存管理
│   │   ├── ContextManager.java      # 上下文管理器
│   │   ├── DefaultContextCompressor.java # 上下文压缩器
│   │   └── SessionManager.java      # 会话管理
│   ├── tools/                       # 工具系统
│   │   ├── Tool.java                # 工具接口
│   │   ├── ToolRegistry.java        # 工具注册表
│   │   └── BuiltinTools.java        # 内置工具实现
│   ├── channels/                    # 消息通道
│   │   └── lark/                    # 飞书集成
│   │       ├── LarkChannel.java     # 飞书通道
│   │       └── LarkWebhookHandler.java # 飞书 Webhook 处理
│   └── plugins/                     # 插件系统
│       ├── Plugin.java              # 插件接口
│       └── PluginManager.java       # 插件管理器
├── main/resources/
│   ├── application.json             # JavaClaw 配置
│   └── logback.xml                  # 日志配置
└── test/java/com/javaclaw/          # 测试代码
```

## 快速开始

### 环境要求

- JDK 21 或更高版本
- Maven 3.9+

### 构建项目

```bash
mvn clean package
```

### 运行应用

```bash
mvn spring-boot:run
```

### 运行测试

```bash
mvn test
```

## API 接口

### HTTP REST API

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/health` | 健康检查 |
| POST | `/v1/chat/completions` | OpenAI 兼容聊天补全 |
| POST | `/v1/chat/stream` | 流式聊天补全 |

### WebSocket RPC

连接地址：`ws://localhost:18789/ws`

**可用方法：**
- `ping` - 测试连接
- `version` - 获取版本信息
- `health` - 系统健康检查

## 配置说明

编辑 `src/main/resources/application.json` 配置文件：

```json
{
  "server": {
    "host": "127.0.0.1",
    "port": 18789
  },
  "models": {
    "default": "openai",
    "providers": {
      "openai": {
        "apiKey": "${OPENAI_API_KEY}",
        "baseUrl": "https://api.openai.com/v1",
        "model": "gpt-4"
      },
      "anthropic": {
        "apiKey": "${ANTHROPIC_API_KEY}",
        "model": "claude-3-5-sonnet-20241022"
      },
      "ollama": {
        "baseUrl": "http://localhost:11434",
        "model": "llama3"
      }
    }
  },
  "context": {
    "maxTokens": 128000,
    "compressThreshold": 100000,
    "compressionRatio": 0.5
  },
  "lark": {
    "appId": "${LARK_APP_ID}",
    "appSecret": "${LARK_APP_SECRET}",
    "botName": "JavaClaw Bot"
  }
}
```

## 架构设计

### Hub-and-Spoke 架构

```
                    ┌─────────────────────────────────────────┐
                    │           Gateway (中央控制平面)          │
                    │  ┌─────────────┐  ┌──────────────────┐  │
                    │  │  WebSocket  │  │  HTTP REST API   │  │
                    │  │   Server    │  │  (OpenAI 兼容)    │  │
                    │  └──────┬──────┘  └────────┬─────────┘  │
                    └─────────┼─────────────────┼──────────────┘
                              │                 │
         ┌────────────────────┼─────────────────┼────────────┐
         │                    │                 │            │
         ▼                    ▼                 ▼            │
    ┌─────────┐         ┌─────────┐      ┌─────────┐        │
    │ Lark    │         │ Model   │      │ Session │        │
    │ Channel │         │ Router  │      │ Manager │        │
    └────┬────┘         └────┬────┘      └────┬────┘        │
         │                   │               │             │
         │            ┌──────┴──────┐         │             │
         │            │             │         │             │
         │            ▼             ▼         │             │
    ┌─────────┐  ┌─────────┐  ┌─────────┐     │             │
    │ OpenAI  │  │Anthropic│  │ Ollama  │     │             │
    │Provider │  │Provider │  │Provider │     │             │
    └─────────┘  └─────────┘  └─────────┘     │             │
                                              │             │
                                    ┌─────────┴─────────┐   │
                                    │  Context Manager  │   │
                                    │  (SQLite + 压缩)  │   │
                                    └───────────────────┘   │
                                                              │
                                              ┌───────────────┘
                                              │
                                    ┌─────────┴─────────┐
                                    │  Tool Registry    │
                                    │  (SPI 插件系统)   │
                                    └───────────────────┘
```

### 消息流程

1. **接收消息** → Gateway 接收来自各渠道的消息
2. **路由分发** → ModelRouter 根据配置选择模型提供者
3. **AI 处理** → 模型提供者调用 AI API 获取响应
4. **工具执行** → ReAct 循环处理工具调用
5. **响应发送** → 将响应通过原始渠道返回

## 许可证

MIT License
