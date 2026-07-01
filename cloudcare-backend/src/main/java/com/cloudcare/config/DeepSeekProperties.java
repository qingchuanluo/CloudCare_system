package com.cloudcare.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "deepseek")
@Getter
@Setter
public class DeepSeekProperties {

    /**
     * 从环境变量 DEEPSEEK_API_KEY 或 application-local.yml 读取，禁止写入版本库
     */
    private String apiKey = "";

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }
}
