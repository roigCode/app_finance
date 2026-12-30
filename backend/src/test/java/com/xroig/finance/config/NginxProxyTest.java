package com.xroig.finance.config;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.images.builder.Transferable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Production topology check: the real {@code frontend/nginx.conf} proxying to the whole
 * application, published on a port other than 80 (as {@code FINANCE_FRONTEND_PORT} allows).
 *
 * <p>Browsers send {@code Origin} on every write. If nginx drops the port from {@code Host},
 * Spring takes the app's own page for a foreign site and rejects the write with
 * {@code 403 Invalid CORS request}, while reads keep working.
 *
 * <p>Own PostgreSQL container for the same reason as {@link DataSeederTest}: this context
 * commits rows, which would leak into the tests sharing {@code PostgresTestBase}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NginxProxyTest {

    private static final Path NGINX_CONF = Path.of("..", "frontend", "nginx.conf");
    private static final String PRODUCTION_BACKEND = "http://backend:8080";
    private static final String ACCOUNT = """
            {"name": "Cuenta corriente", "type": "Banco", "initialBalance": 100}
            """;

    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalServerPort private int backendPort;

    private final HttpClient client = HttpClient.newHttpClient();
    private GenericContainer<?> nginx;

    @BeforeAll
    void startNginx() throws IOException {
        String conf = Files.readString(NGINX_CONF);
        assertThat(conf).contains(PRODUCTION_BACKEND);

        Testcontainers.exposeHostPorts(backendPort);
        nginx = new GenericContainer<>("nginx:1.27-alpine")
                .withExposedPorts(80)
                .withCopyToContainer(
                        Transferable.of(conf.replace(PRODUCTION_BACKEND,
                                "http://host.testcontainers.internal:" + backendPort)),
                        "/etc/nginx/conf.d/default.conf");
        nginx.start();
    }

    @AfterAll
    void stopNginx() {
        if (nginx != null) {
            nginx.stop();
        }
    }

    @Test
    void acceptsWritesFromItsOwnPageOnANonDefaultPort() throws Exception {
        HttpResponse<String> response = createAccountFrom(appUrl());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    @Test
    void stillRejectsWritesFromAnotherSite() throws Exception {
        HttpResponse<String> response = createAccountFrom("http://otra-web.example");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(403);
    }

    private String appUrl() {
        return "http://" + nginx.getHost() + ":" + nginx.getMappedPort(80);
    }

    private HttpResponse<String> createAccountFrom(String origin) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(appUrl() + "/api/accounts"))
                .header("Content-Type", "application/json")
                .header("Origin", origin)
                .POST(HttpRequest.BodyPublishers.ofString(ACCOUNT))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
