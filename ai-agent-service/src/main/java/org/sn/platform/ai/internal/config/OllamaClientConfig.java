package org.sn.platform.ai.internal.config;

import okhttp3.OkHttpClient;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.OkHttp3ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class OllamaClientConfig {

    @Bean
    @Primary
    public OllamaApi ollamaApi(
            @Value("${spring.ai.ollama.base-url}") String baseUrl,
            OllamaTimeoutProperties timeoutProperties
    ) {
        OkHttpClient httpClient = new OkHttpClient.Builder()
                .connectTimeout(timeoutProperties.getConnectTimeout())
                .readTimeout(timeoutProperties.getReadTimeout())
                .writeTimeout(timeoutProperties.getWriteTimeout())
                .build();

        RestClient.Builder restClientBuilder = RestClient.builder()
                .requestFactory(new OkHttp3ClientHttpRequestFactory(httpClient));

        return OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(restClientBuilder)
                .build();
    }
}
