package com.openautomate.localagent;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.ComponentScan;

/**
 * Standalone OpenAutomate Personal Local Agent entrypoint.
 * Headless runtime (zero inbound HTTP ports, zero database/AMQP/Redis dependencies).
 */
@SpringBootApplication
@ComponentScan(basePackages = {
        "com.openautomate.localagent",
        "com.openautomate.service.execution",
        "com.openautomate.service.data"
})
public class LocalAgentApplication {

    public static void main(String[] args) {
        new SpringApplicationBuilder(LocalAgentApplication.class)
                .web(WebApplicationType.NONE)
                .run(args);
    }
}
