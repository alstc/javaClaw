package com.javaclaw.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 配置加载器 - 负责加载和验证JavaClaw配置
 *
 * 功能说明:
 * 1. 从JSON文件加载配置
 * 2. 验证配置的正确性
 * 3. 提供配置默认值
 * 4. 支持配置热重载（未来扩展）
 *
 * 配置加载顺序:
 * 1. 从配置文件加载 (application.json)
 * 2. 验证必需字段
 * 3. 缺失字段使用默认值
 *
 * 配置结构:
 * {
 *   "gateway": {...},      // 网关配置
 *   "channels": {...},     // 通道配置
 *   "agents": {...},       // Agent配置
 *   "memory": {...},       // 记忆存储配置
 *   "plugins": {...},      // 插件配置
 *   "logging": {...}       // 日志配置
 * }
 */
@Configuration
public class ConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(ConfigLoader.class);

    /** 配置文件路径 */
    @Value("${javaclaws.config.path:src/main/resources/application.json}")
    private String configPath;

    /** 加载后的配置对象 */
    private JavaClawConfig config;

    /** JSON处理器 */
    private final ObjectMapper objectMapper;

    public ConfigLoader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 初始化配置加载器
     */
    @PostConstruct
    public void init() throws IOException {
        Path path = Paths.get(configPath);

        if (Files.exists(path)) {
            log.info("正在从以下路径加载配置: {}", path.toAbsolutePath());
            byte[] content = Files.readAllBytes(path);
            config = objectMapper.readValue(content, JavaClawConfig.class);
            validateConfig();
        } else {
            log.warn("配置文件未找到，使用默认配置");
            config = createDefaultConfig();
        }

        log.info("配置加载成功");
    }

    /**
     * 验证配置的正确性
     */
    private void validateConfig() {
        if (config.getGateway() == null) {
            throw new IllegalArgumentException("网关配置是必需的");
        }

        if (config.getGateway().getPort() <= 0 || config.getGateway().getPort() > 65535) {
            throw new IllegalArgumentException("无效的网关端口: " + config.getGateway().getPort());
        }
    }

    /**
     * 创建默认配置
     */
    private JavaClawConfig createDefaultConfig() {
        JavaClawConfig cfg = new JavaClawConfig();

        // 网关默认配置
        GatewayConfig gateway = new GatewayConfig();
        gateway.setHost("127.0.0.1");
        gateway.setPort(18789);
        gateway.setWebSocketEnabled(true);
        gateway.setHttpApiEnabled(true);

        // 认证配置
        AuthConfig auth = new AuthConfig();
        auth.setEnabled(true);
        auth.setToken("default-token");
        gateway.setAuth(auth);
        cfg.setGateway(gateway);

        // 通道配置
        ChannelsConfig channels = new ChannelsConfig();
        cfg.setChannels(channels);

        // Agent默认配置
        AgentsConfig agents = new AgentsConfig();
        AgentConfig defaultAgent = new AgentConfig();
        defaultAgent.setModel("openai/gpt-4o");
        defaultAgent.setSystemPrompt("You are a helpful assistant.");
        defaultAgent.setTools(new ArrayList<>(List.of("bash", "file_read")));
        agents.setDefaultAgent(defaultAgent);
        agents.setMapping(new HashMap<>());
        cfg.setAgents(agents);

        // 记忆存储配置
        MemoryConfig memory = new MemoryConfig();
        memory.setProvider("sqlite");
        memory.setPath("~/.javaclaws/memory.db");
        cfg.setMemory(memory);

        // 插件配置
        PluginsConfig plugins = new PluginsConfig();
        plugins.setDirectories(new ArrayList<>(List.of("./plugins")));
        plugins.setEnabled(true);
        cfg.setPlugins(plugins);

        return cfg;
    }

    public JavaClawConfig getConfig() {
        return config;
    }

    /** 根配置类 */
    public static class JavaClawConfig {
        private GatewayConfig gateway;
        private ChannelsConfig channels;
        private AgentsConfig agents;
        private MemoryConfig memory;
        private ContextConfig context;
        private PluginsConfig plugins;
        private LoggingConfig logging;

        public JavaClawConfig() {
        }

        public GatewayConfig getGateway() {
            return gateway;
        }

        public void setGateway(GatewayConfig gateway) {
            this.gateway = gateway;
        }

        public ChannelsConfig getChannels() {
            return channels;
        }

        public void setChannels(ChannelsConfig channels) {
            this.channels = channels;
        }

        public AgentsConfig getAgents() {
            return agents;
        }

        public void setAgents(AgentsConfig agents) {
            this.agents = agents;
        }

        public MemoryConfig getMemory() {
            return memory;
        }

        public void setMemory(MemoryConfig memory) {
            this.memory = memory;
        }

        public ContextConfig getContext() {
            return context;
        }

        public void setContext(ContextConfig context) {
            this.context = context;
        }

        public PluginsConfig getPlugins() {
            return plugins;
        }

        public void setPlugins(PluginsConfig plugins) {
            this.plugins = plugins;
        }

        public LoggingConfig getLogging() {
            return logging;
        }

        public void setLogging(LoggingConfig logging) {
            this.logging = logging;
        }
    }

    /** 网关配置 */
    public static class GatewayConfig {
        private String host = "127.0.0.1";
        private int port = 18789;
        private boolean webSocketEnabled = true;
        private boolean httpApiEnabled = true;
        private AuthConfig auth;

        public GatewayConfig() {
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public boolean isWebSocketEnabled() {
            return webSocketEnabled;
        }

        public void setWebSocketEnabled(boolean webSocketEnabled) {
            this.webSocketEnabled = webSocketEnabled;
        }

        public boolean isHttpApiEnabled() {
            return httpApiEnabled;
        }

        public void setHttpApiEnabled(boolean httpApiEnabled) {
            this.httpApiEnabled = httpApiEnabled;
        }

        public AuthConfig getAuth() {
            return auth;
        }

        public void setAuth(AuthConfig auth) {
            this.auth = auth;
        }
    }

    /** 认证配置 */
    public static class AuthConfig {
        private boolean enabled = true;
        private String token;

        public AuthConfig() {
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getToken() {
            return token;
        }

        public void setToken(String token) {
            this.token = token;
        }
    }

    /** 通道配置 */
    public static class ChannelsConfig {
        private LarkConfig lark;
        private ChannelConfig telegram;
        private ChannelConfig discord;
        private ChannelConfig webchat;
        private ChannelConfig slack;
        private ChannelConfig whatsapp;
        private ChannelConfig signal;

        public ChannelsConfig() {
        }

        public LarkConfig getLark() {
            return lark;
        }

        public void setLark(LarkConfig lark) {
            this.lark = lark;
        }

        public ChannelConfig getTelegram() {
            return telegram;
        }

        public void setTelegram(ChannelConfig telegram) {
            this.telegram = telegram;
        }

        public ChannelConfig getDiscord() {
            return discord;
        }

        public void setDiscord(ChannelConfig discord) {
            this.discord = discord;
        }

        public ChannelConfig getWebchat() {
            return webchat;
        }

        public void setWebchat(ChannelConfig webchat) {
            this.webchat = webchat;
        }

        public ChannelConfig getSlack() {
            return slack;
        }

        public void setSlack(ChannelConfig slack) {
            this.slack = slack;
        }

        public ChannelConfig getWhatsapp() {
            return whatsapp;
        }

        public void setWhatsapp(ChannelConfig whatsapp) {
            this.whatsapp = whatsapp;
        }

        public ChannelConfig getSignal() {
            return signal;
        }

        public void setSignal(ChannelConfig signal) {
            this.signal = signal;
        }
    }

    /** 飞书通道配置 */
    public static class LarkConfig {
        private boolean enabled = false;
        private String appId;
        private String appSecret;
        private String botName = "JavaClaw Bot";
        private String verificationToken;
        private String encryptKey;
        private List<String> allowFrom = new ArrayList<>();

        public LarkConfig() {
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getAppId() {
            return appId;
        }

        public void setAppId(String appId) {
            this.appId = appId;
        }

        public String getAppSecret() {
            return appSecret;
        }

        public void setAppSecret(String appSecret) {
            this.appSecret = appSecret;
        }

        public String getBotName() {
            return botName;
        }

        public void setBotName(String botName) {
            this.botName = botName;
        }

        public String getVerificationToken() {
            return verificationToken;
        }

        public void setVerificationToken(String verificationToken) {
            this.verificationToken = verificationToken;
        }

        public String getEncryptKey() {
            return encryptKey;
        }

        public void setEncryptKey(String encryptKey) {
            this.encryptKey = encryptKey;
        }

        public List<String> getAllowFrom() {
            return allowFrom;
        }

        public void setAllowFrom(List<String> allowFrom) {
            this.allowFrom = allowFrom;
        }
    }

    /** 单个通道配置 */
    public static class ChannelConfig {
        private boolean enabled = false;
        private String botToken;
        private List<String> allowFrom = new ArrayList<>();
        private Map<String, Object> groups = new HashMap<>();

        public ChannelConfig() {
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBotToken() {
            return botToken;
        }

        public void setBotToken(String botToken) {
            this.botToken = botToken;
        }

        public List<String> getAllowFrom() {
            return allowFrom;
        }

        public void setAllowFrom(List<String> allowFrom) {
            this.allowFrom = allowFrom;
        }

        public Map<String, Object> getGroups() {
            return groups;
        }

        public void setGroups(Map<String, Object> groups) {
            this.groups = groups;
        }
    }

    /** Agent配置 */
    public static class AgentsConfig {
        private AgentConfig defaultAgent;
        private Map<String, AgentConfig> mapping = new HashMap<>();

        public AgentsConfig() {
        }

        public AgentConfig getDefaultAgent() {
            return defaultAgent;
        }

        public void setDefaultAgent(AgentConfig defaultAgent) {
            this.defaultAgent = defaultAgent;
        }

        public Map<String, AgentConfig> getMapping() {
            return mapping;
        }

        public void setMapping(Map<String, AgentConfig> mapping) {
            this.mapping = mapping;
        }
    }

    /** 单个Agent配置 */
    public static class AgentConfig {
        private String model;
        private String systemPrompt;
        private List<String> tools = new ArrayList<>();
        private String workspace;

        public AgentConfig() {
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public String getSystemPrompt() {
            return systemPrompt;
        }

        public void setSystemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
        }

        public List<String> getTools() {
            return tools;
        }

        public void setTools(List<String> tools) {
            this.tools = tools;
        }

        public String getWorkspace() {
            return workspace;
        }

        public void setWorkspace(String workspace) {
            this.workspace = workspace;
        }
    }

    /** 记忆存储配置 */
    public static class MemoryConfig {
        private String provider = "sqlite";
        private String path = "~/.javaclaws/memory.db";

        public MemoryConfig() {
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }
    }

    /** 插件配置 */
    public static class PluginsConfig {
        private List<String> directories = new ArrayList<>();
        private boolean enabled = true;

        public PluginsConfig() {
        }

        public List<String> getDirectories() {
            return directories;
        }

        public void setDirectories(List<String> directories) {
            this.directories = directories;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /** 日志配置 */
    public static class LoggingConfig {
        private String level = "INFO";
        private String format = "json";

        public LoggingConfig() {
        }

        public String getLevel() {
            return level;
        }

        public void setLevel(String level) {
            this.level = level;
        }

        public String getFormat() {
            return format;
        }

        public void setFormat(String format) {
            this.format = format;
        }
    }

    /** 上下文配置 */
    public static class ContextConfig {
        private int maxTokens = 6000;
        private int warningThreshold = 5000;
        private int compressThreshold = 5500;
        private int maxMessages = 1000;
        private String compressionStrategy = "default";

        public ContextConfig() {
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }

        public int getWarningThreshold() {
            return warningThreshold;
        }

        public void setWarningThreshold(int warningThreshold) {
            this.warningThreshold = warningThreshold;
        }

        public int getCompressThreshold() {
            return compressThreshold;
        }

        public void setCompressThreshold(int compressThreshold) {
            this.compressThreshold = compressThreshold;
        }

        public int getMaxMessages() {
            return maxMessages;
        }

        public void setMaxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
        }

        public String getCompressionStrategy() {
            return compressionStrategy;
        }

        public void setCompressionStrategy(String compressionStrategy) {
            this.compressionStrategy = compressionStrategy;
        }
    }
}
