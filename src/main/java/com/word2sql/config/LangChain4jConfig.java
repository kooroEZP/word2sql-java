package com.word2sql.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * LangChain4j 配置 - 支持多模型切换
 * 通过配置文件切换不同的LLM提供商（OpenAI / 兼容API / 本地模型）
 */
@Configuration
public class LangChain4jConfig {

    @Value("${langchain4j.model.base-url:http://localhost:11434/v1}")
    private String baseUrl;

    @Value("${langchain4j.model.api-key:ollama}")
    private String apiKey;

    @Value("${langchain4j.model.model-name:qwen2.5:14b}")
    private String modelName;

    @Value("${langchain4j.model.temperature:0.1}")
    private double temperature;

    @Value("${langchain4j.model.max-tokens:4096}")
    private int maxTokens;

    @Value("${langchain4j.model.timeout:120}")
    private int timeoutSeconds;

    @Bean
    public ChatLanguageModel chatLanguageModel() {
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .maxRetries(2)
                .logRequests(true)
                .logResponses(true)
                .build();
    }
}
