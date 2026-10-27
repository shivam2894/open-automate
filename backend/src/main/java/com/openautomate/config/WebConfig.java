package com.openautomate.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${openautomate.cors.allowed-origins:}")
    private String additionalOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> defaultApiOrigins = new ArrayList<>(Arrays.asList(
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "http://localhost:5174",
                "http://127.0.0.1:5174",
                "http://localhost:5175",
                "http://127.0.0.1:5175",
                "http://localhost:517*",
                "http://127.0.0.1:517*",
                "http://localhost:3000",
                "http://127.0.0.1:3000"
        ));

        if (additionalOrigins != null && !additionalOrigins.isBlank()) {
            Arrays.stream(additionalOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(defaultApiOrigins::add);
        }

        registry.addMapping("/api/**")
                .allowedOriginPatterns(defaultApiOrigins.toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
                .allowedHeaders("*")
                .exposedHeaders("ETag", "If-Match", "Location", "X-Correlation-ID")
                .allowCredentials(true);

        List<String> traceOrigins = new ArrayList<>(defaultApiOrigins);
        traceOrigins.add("http://localhost:8080");
        traceOrigins.add("http://127.0.0.1:8080");

        registry.addMapping("/trace-viewer/**")
                .allowedOriginPatterns(traceOrigins.toArray(new String[0]))
                .allowedMethods("GET", "HEAD", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("ETag");
    }
}
