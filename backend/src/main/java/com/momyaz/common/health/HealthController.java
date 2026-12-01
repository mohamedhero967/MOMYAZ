package com.momyaz.common.health;

import com.momyaz.common.config.MomyazProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Health", description = "Service health and active provider diagnostics")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final MomyazProperties properties;

    public HealthController(DataSource dataSource, MomyazProperties properties) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.properties = properties;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "Health check", description = "Public endpoint verifying API and database availability.")
    public HealthResponse health() {
        String dbStatus = "UP";
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        } catch (Exception ex) {
            dbStatus = "DOWN";
        }
        return new HealthResponse(
                "UP".equals(dbStatus) ? "UP" : "DEGRADED",
                Instant.now(),
                dbStatus,
                Map.of(
                        "storage", properties.getStorage().getProvider(),
                        "ai", properties.getAi().getProvider(),
                        "livekit", properties.getLivekit().getProvider(),
                        "push", properties.getPush().getProvider(),
                        "transcription", properties.getTranscription().getProvider()
                )
        );
    }

    public record HealthResponse(
            @Schema(example = "UP") String status,
            @Schema(example = "2026-11-29T15:00:00Z") Instant timestamp,
            @Schema(example = "UP") String database,
            Map<String, String> providers
    ) {}
}
