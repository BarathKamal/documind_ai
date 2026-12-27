/*
 * Configures the typed RAG service properties and timeout-aware RestClient bean.
 */
package com.documind.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({RagServiceProperties.class, ChatRateLimitProperties.class})
public class RagClientConfig {
    // Builds the shared RAG HTTP client with a configurable connection timeout.
    @Bean
    RestClient ragRestClient(RagServiceProperties properties) {
        return restClient(properties, properties.queryTimeout());
    }

    // Builds a short-timeout client for health probes.
    @Bean
    @Qualifier("ragHealthRestClient")
    RestClient ragHealthRestClient(RagServiceProperties properties) {
        return restClient(properties, properties.healthTimeout());
    }

    // Builds an RAG client with the selected read timeout and shared connect timeout.
    private RestClient restClient(RagServiceProperties properties, java.time.Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(factory).build();
    }
}
