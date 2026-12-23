package com.flowsuite.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.mail")
public class MailProperties {

    private boolean enabled = true;
    private String from = "no-reply@flowsuite.local";
    private String frontendBaseUrl = "http://localhost:5173";
    private long deduplicationWindowSeconds = 60L;
}
