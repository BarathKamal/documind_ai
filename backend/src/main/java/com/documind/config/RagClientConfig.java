/*
 * Configures the typed RAG service properties and timeout-aware RestClient bean.
 */
package com.documind.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({RagServiceProperties.class, ChatRateLimitProperties.class})
public class RagClientConfig {
    // Builds the shared RAG HTTP client with a configurable connection timeout.
    @Bean
    RestClient ragRestClient(RagServiceProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(properties.queryTimeout());
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(factory).build();
    }
}
