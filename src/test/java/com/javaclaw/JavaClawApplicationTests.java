package com.javaclaw;

import com.javaclaw.config.ConfigLoader;
import com.javaclaw.gateway.rpc.RpcMethodRegistry;
import com.javaclaw.sessions.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for JavaClaw core components
 */
@SpringBootTest
class JavaClawApplicationTests {

    @Autowired
    private ConfigLoader configLoader;

    @Autowired
    private RpcMethodRegistry rpcMethodRegistry;

    @Autowired
    private SessionManager sessionManager;

    @Test
    void contextLoads() {
        assertNotNull(configLoader);
        assertNotNull(rpcMethodRegistry);
        assertNotNull(sessionManager);
    }

    @Test
    void configLoadedSuccessfully() {
        assertNotNull(configLoader.getConfig());
        assertNotNull(configLoader.getConfig().getGateway());
        assertEquals(18789, configLoader.getConfig().getGateway().getPort());
    }

    @Test
    void rpcMethodsRegistered() {
        assertTrue(rpcMethodRegistry.getMethodCount() > 0);
    }

    @Test
    void sessionCreationAndRetrieval() {
        String sessionId = sessionManager.createSession("test-channel", "test-user").getSessionId();
        
        assertNotNull(sessionId);
        
        var session = sessionManager.getSession(sessionId);
        assertNotNull(session);
        assertEquals("test-channel", session.getChannelId());
        assertEquals("test-user", session.getUserId());
    }

    @Test
    void healthEndpointShouldReturnHealthy() {
        var response = rpcMethodRegistry.execute("health", null);
        assertTrue(response.contains("healthy"));
    }

    @Test
    void pingEndpointShouldReturnPong() {
        var response = rpcMethodRegistry.execute("ping", null);
        assertTrue(response.contains("pong"));
    }
}