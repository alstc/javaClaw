package com.javaclaw.gateway;

import com.javaclaw.config.ConfigLoader;
import com.javaclaw.gateway.rpc.RpcMethodRegistry;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * 网关服务器 - JavaClaw的中央控制平面
 *
 * 职责说明:
 * 1. 启动Netty WebSocket服务器，监听客户端连接
 * 2. 处理JSON-RPC协议的WebSocket消息
 * 3. 管理服务器生命周期（启动/停止）
 *
 * 消息流程:
 * 客户端 --WebSocket--> GatewayServer --RPC--> 各个处理器
 *
 * @see WebSocketFrameHandler WebSocket消息处理
 * @see RpcMethodRegistry RPC方法注册
 */
@Component
public class GatewayServer {

    private static final Logger log = LoggerFactory.getLogger(GatewayServer.class);

    /** 配置加载器，用于获取网关配置 */
    private final ConfigLoader configLoader;

    /** RPC方法注册表，用于处理客户端请求 */
    private final RpcMethodRegistry rpcMethodRegistry;

    /** Boss线程组 - 负责接收客户端连接 */
    private EventLoopGroup bossGroup;

    /** Worker线程组 - 负责处理已连接的客户端通道 */
    private EventLoopGroup workerGroup;

    /** 服务器通道Future，用于管理服务器生命周期 */
    private ChannelFuture serverChannelFuture;

    public GatewayServer(ConfigLoader configLoader, RpcMethodRegistry rpcMethodRegistry) {
        this.configLoader = configLoader;
        this.rpcMethodRegistry = rpcMethodRegistry;
    }

    /**
     * 启动网关服务器
     *
     * 初始化流程:
     * 1. 检查WebSocket是否启用
     * 2. 创建Boss和Worker线程组
     * 3. 配置Netty ServerBootstrap
     * 4. 绑定端口并启动服务器
     *
     * 通道pipeline配置:
     * - HttpServerCodec: HTTP请求/响应编解码器
     * - HttpObjectAggregator: 将多个HTTP消息聚合为完整请求
     * - WebSocketServerProtocolHandler: WebSocket协议处理器
     * - WebSocketFrameHandler: 自定义WebSocket帧处理器
     */
    @PostConstruct
    public void start() {
        // 检查WebSocket是否启用，未启用则跳过启动
        if (!configLoader.getConfig().getGateway().isWebSocketEnabled()) {
            log.info("WebSocket服务器已禁用");
            return;
        }

        // 从配置中获取服务器地址和端口
        int port = configLoader.getConfig().getGateway().getPort();
        String host = configLoader.getConfig().getGateway().getHost();

        // 创建线程组
        // Boss线程数设为1，因为只有一个ServerSocketChannel需要管理
        // Worker线程数默认为CPU核心数的2倍
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        try {
            // 创建ServerBootstrap，这是Netty服务器启动的引导类
            ServerBootstrap b = new ServerBootstrap();

            // 配置线程组和通道类型
            b.group(bossGroup, workerGroup)
                    .channel(NioServerSocketChannel.class)  // 使用NIO套接字通道
                    .option(ChannelOption.SO_BACKLOG, 100)   // 连接队列长度
                    .handler(new LoggingHandler(LogLevel.INFO))  // 日志处理器
                    // 配置子通道（客户端连接）的处理器
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        public void initChannel(SocketChannel ch) {
                            // 获取通道的pipeline并添加处理器
                            ch.pipeline()
                                    // HTTP编解码器 - 将字节流编解码为HTTP请求/响应
                                    .addLast(new HttpServerCodec())
                                    // 聚合器 - 将分段HTTP消息聚合成完整消息
                                    // 65536 = 最大消息大小（字节）
                                    .addLast(new HttpObjectAggregator(65536))
                                    // WebSocket协议处理器
                                    // "/ws" = WebSocket握手路径
                                    .addLast(new WebSocketServerProtocolHandler("/ws"))
                                    // 自定义WebSocket帧处理器
                                    .addLast(new WebSocketFrameHandler(rpcMethodRegistry));
                        }
                    });

            // 绑定端口并同步等待完成
            serverChannelFuture = b.bind(host, port).sync();
            log.info("WebSocket网关服务器已启动 on {}:{}", host, port);

            // 使用非阻塞方式等待服务器通道关闭
            // 不再使用 sync() 阻塞主线程，否则会阻止 Spring Boot 启动
            serverChannelFuture.channel().closeFuture().addListener(future -> {
                log.info("WebSocket网关服务器通道已关闭");
            });

        } catch (InterruptedException e) {
            // 线程被中断时，重置中断状态
            Thread.currentThread().interrupt();
            log.error("网关服务器被中断", e);
        } finally {
            // 关闭线程组，释放资源
            // shutdownGracefully() 会在关闭前处理完已提交的任务
            bossGroup.shutdownGracefully();
            workerGroup.shutdownGracefully();
        }
    }

    /**
     * 停止网关服务器
     *
     * 关闭流程:
     * 1. 关闭服务器通道（停止接受新连接）
     * 2. 关闭Boss线程组
     * 3. 关闭Worker线程组
     *
     * 使用@PreDestroy注解确保在Spring容器关闭前调用
     */
    @PreDestroy
    public void stop() {
        // 关闭服务器通道
        if (serverChannelFuture != null) {
            serverChannelFuture.channel().close();
        }

        // 优雅关闭线程组
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
        if (workerGroup != null) {
            workerGroup.shutdownGracefully();
        }

        log.info("网关服务器已停止");
    }
}