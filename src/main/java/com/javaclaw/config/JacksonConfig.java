package com.javaclaw.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Jackson配置类 - 独立配置ObjectMapper避免循环依赖
 */
@Configuration
public class JacksonConfig {

    /**
     * 创建Jackson ObjectMapper
     * 使用默认命名策略以匹配JSON配置文件中的驼峰命名
     */
    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        // 不设置特定命名策略，使用默认的驼峰命名
        return mapper;
    }
}