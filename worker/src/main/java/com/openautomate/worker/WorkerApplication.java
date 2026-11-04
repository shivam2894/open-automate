package com.openautomate.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Main entry point for the standalone OpenAutomate Grid Worker application.
 * Runs as a headless, independent process without an embedded web server or inbound ports.
 */
@SpringBootApplication(scanBasePackages = {
        "com.openautomate.worker",
        "com.openautomate.service.execution",
        "com.openautomate.service.data"
})
public class WorkerApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(WorkerApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.run(args);
    }
}

