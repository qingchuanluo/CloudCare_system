package com.cloudcare.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2q.AllMiniLmL6V2QuantizedEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class LangChain4jConfig {

    @Bean
    public EmbeddingModel embeddingModel() {
        return new AllMiniLmL6V2QuantizedEmbeddingModel();
    }

    @Bean
    @ConditionalOnExpression("'${deepseek.api-key:}'.length() > 0")
    public ChatLanguageModel chatLanguageModel(
            DeepSeekProperties deepSeekProperties,
            @Value("${langchain4j.chat.model:deepseek-chat}") String model,
            @Value("${langchain4j.chat.base-url:https://api.deepseek.com}") String baseUrl) {
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(deepSeekProperties.getApiKey())
                .modelName(model)
                .timeout(Duration.ofSeconds(60))
                .build();
    }
}
