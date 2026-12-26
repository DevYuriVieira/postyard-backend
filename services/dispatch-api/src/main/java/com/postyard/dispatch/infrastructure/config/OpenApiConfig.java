package com.postyard.dispatch.infrastructure.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI postyardOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Postyard Dispatch API")
                        .version("1.0.0")
                        .description("Event-driven email dispatch ingestion, transactional outbox, and real-time cluster state API."));
    }
}
