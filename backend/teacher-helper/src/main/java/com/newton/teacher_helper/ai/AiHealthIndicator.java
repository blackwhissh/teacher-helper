package com.newton.teacher_helper.ai;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
public class AiHealthIndicator implements HealthIndicator {

    private final AiConnectionCheckService connectionCheckService;

    public AiHealthIndicator(AiConnectionCheckService connectionCheckService) {
        this.connectionCheckService = connectionCheckService;
    }

    @Override
    public Health health() {
        AiConnectionCheckService.AiConnectionCheckResult result = connectionCheckService.getLastResult();

        if (result == null) {
            return Health.status("UNKNOWN").build();
        }

        Health.Builder builder;
        switch (result.status()) {
            case UP -> builder = Health.up();
            case DOWN -> builder = Health.down();
            default -> builder = Health.status("UNKNOWN");
        }

        // Keep health payload concise.
        if (result.checkedAt() != null) {
            builder.withDetail("checkedAt", result.checkedAt().toString());
        }
        if (result.responsePreview() != null) {
            builder.withDetail("responsePreview", result.responsePreview());
        }
        if (result.errorType() != null) {
            builder.withDetail("errorType", result.errorType());
        }
        if (result.message() != null) {
            builder.withDetail("message", result.message());
        }

        return builder.build();
    }
}

