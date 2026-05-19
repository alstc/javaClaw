package com.javaclaw.plugins;

import com.javaclaw.channels.ChannelPlugin;
import com.javaclaw.gateway.rpc.RpcMethodRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ServiceLoader;

/**
 * 插件管理器 - 通过Java SPI实现的可扩展插件系统
 *
 * 功能说明:
 * 1. 发现和加载插件
 * 2. 管理插件生命周期
 * 3. 注册插件提供的扩展功能
 *
 * 插件类型:
 * - Channel Plugin: 消息通道扩展（Telegram, Discord等）
 * - Tool Plugin: 工具扩展（新的Agent工具）
 * - Gateway RPC Method: RPC方法扩展
 * - HTTP Route Handler: HTTP路由扩展
 *
 * 加载机制:
 * 1. 通过Java SPI (ServiceLoader) 自动发现
 * 2. 从配置的目录手动加载JAR包
 *
 * SPI使用方式:
 * 在插件JAR的META-INF/services/com.javaclaw.channels.ChannelPlugin
 * 文件中注册实现类
 */
@Component
public class PluginManager {

    private static final Logger log = LoggerFactory.getLogger(PluginManager.class);

    /** RPC方法注册表，用于注册插件提供的RPC方法 */
    private final RpcMethodRegistry rpcMethodRegistry;

    /**
     * 构造函数
     */
    public PluginManager(RpcMethodRegistry rpcMethodRegistry) {
        this.rpcMethodRegistry = rpcMethodRegistry;
    }

    /**
     * 初始化插件系统
     *
     * Spring容器创建后自动调用
     * 扫描并加载所有可用插件
     */
    @PostConstruct
    public void init() {
        log.info("正在初始化插件系统");
        discoverPlugins();
    }

    /**
     * 发现插件
     *
     * 通过Java SPI机制自动发现插件
     */
    private void discoverPlugins() {
        discoverChannelPlugins();
    }

    /**
     * 发现通道插件
     *
     * 使用ServiceLoader发现实现了ChannelPlugin接口的类
     */
    private void discoverChannelPlugins() {
        try {
            // 使用ServiceLoader加载ChannelPlugin实现
            ServiceLoader<ChannelPlugin.ChannelPluginInterface> loader =
                ServiceLoader.load(ChannelPlugin.ChannelPluginInterface.class);

            // 遍历并注册发现的插件
            for (ChannelPlugin.ChannelPluginInterface plugin : loader) {
                log.info("发现通道插件: {}", plugin.getId());
            }
        } catch (Exception e) {
            log.warn("发现通道插件时发生错误", e);
        }
    }

    /**
     * 从指定目录加载插件
     *
     * 用于加载用户自定义的JAR插件
     *
     * @param directory 插件目录路径
     */
    public void loadPluginsFromDirectory(String directory) {
        File dir = new File(directory);

        // 检查目录是否存在
        if (!dir.exists() || !dir.isDirectory()) {
            log.warn("插件目录不存在或不是目录: {}", directory);
            return;
        }

        // 获取目录中的所有JAR文件
        File[] jarFiles = dir.listFiles((d, name) -> name.endsWith(".jar"));
        if (jarFiles == null) {
            return;
        }

        log.info("在目录 {} 中找到 {} 个JAR文件", directory, jarFiles.length);

        try {
            // 将JAR文件转换为URL数组
            URL[] urls = new URL[jarFiles.length];
            for (int i = 0; i < jarFiles.length; i++) {
                urls[i] = jarFiles[i].toURI().toURL();
            }

            // 创建自定义类加载器
            // parent为当前类的类加载器，确保能访问项目中的类
            URLClassLoader classLoader = new URLClassLoader(urls, getClass().getClassLoader());

            // 使用ServiceLoader加载插件
            ServiceLoader<ChannelPlugin.ChannelPluginInterface> loader =
                ServiceLoader.load(ChannelPlugin.ChannelPluginInterface.class, classLoader);

            // 遍历并注册加载的插件
            for (ChannelPlugin.ChannelPluginInterface plugin : loader) {
                log.info("从目录加载插件: {}", plugin.getId());
            }

            // 关闭类加载器，释放资源
            classLoader.close();

        } catch (Exception e) {
            log.error("从目录加载插件时发生错误: {}", directory, e);
        }
    }
}
