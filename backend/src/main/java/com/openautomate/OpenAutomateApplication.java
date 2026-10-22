package com.openautomate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@org.springframework.scheduling.annotation.EnableScheduling
public class OpenAutomateApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpenAutomateApplication.class, args);
    }
}
