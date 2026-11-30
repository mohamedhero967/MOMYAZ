package com.momyaz;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base integration test class.
 * Uses Testcontainers with pgvector/pgvector:pg16 whenever Docker is available;
 * automatically falls back to H2 (PostgreSQL compatibility mode) with Flyway + ddl-auto=validate
 * in environments where Docker is not installed.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    private static final boolean DOCKER_AVAILABLE = detectDocker();
    private static final PostgreSQLContainer<?> POSTGRES;
    private static final Path TEMP_STORAGE_DIR;

    static {
        try {
            TEMP_STORAGE_DIR = Files.createTempDirectory("momyaz-test-storage-");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to create temp storage dir", ex);
        }
        if (DOCKER_AVAILABLE) {
            POSTGRES = new PostgreSQLContainer<>(
                    DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
                    .withDatabaseName("momyaz_test")
                    .withUsername("momyaz")
                    .withPassword("momyaz_test");
            POSTGRES.start();
        } else {
            POSTGRES = null;
        }
    }

    private static boolean detectDocker() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ex) {
            return false;
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        if (POSTGRES != null) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
            registry.add("spring.flyway.locations", () -> "classpath:db/migration/postgresql");
        } else {
            registry.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:momyaz_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.datasource.username", () -> "sa");
            registry.add("spring.datasource.password", () -> "");
            registry.add("spring.flyway.locations", () -> "classpath:db/migration/h2");
        }
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("momyaz.storage.provider", () -> "local");
        registry.add("momyaz.storage.local-dir", () -> TEMP_STORAGE_DIR.toAbsolutePath().toString());
        registry.add("momyaz.ai.provider", () -> "fake");
        registry.add("momyaz.livekit.provider", () -> "fake");
        registry.add("momyaz.push.provider", () -> "noop");
        registry.add("momyaz.transcription.provider", () -> "fake");
        registry.add("momyaz.seed.enabled", () -> "true");
    }
}
