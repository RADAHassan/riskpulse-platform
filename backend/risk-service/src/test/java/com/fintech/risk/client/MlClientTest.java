package com.fintech.risk.client;

import com.fintech.risk.config.MlProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class MlClientTest {

    private static final String VALID_JSON = """
            {"prediction":"LEGIT","probability":0.05,"uncertainty":0.10,
             "modelVersion":"v3","inferenceTimeMs":12}""";

    private HttpServer server;
    private ExecutorService executor;
    private final AtomicInteger calls = new AtomicInteger();

    private SimpleMeterRegistry registry;
    private CircuitBreaker breaker;

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
        if (executor != null) executor.shutdownNow();
    }

    // ------------------------------------------------------------------ outils

    /** Démarre un faux service ML. Chaque requête incrémente `calls` avant d'appeler le handler. */
    private int startServer(HttpHandler handler) throws IOException {
        executor = Executors.newCachedThreadPool();
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(executor);
        server.createContext("/predict", exchange -> {
            calls.incrementAndGet();
            handler.handle(exchange);
        });
        server.start();
        return server.getAddress().getPort();
    }

    private static void reply(HttpExchange ex, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }

    /** Construit un MlClient avec le même circuit breaker que MlConfig (10 appels, 50 %, 30 s). */
    private MlClient client(int port, int readTimeoutMs, int maxRetries) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(200)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        RestClient rest = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestFactory(factory)
                .build();

        breaker = CircuitBreaker.of("ml-test", CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build());
        registry = new SimpleMeterRegistry();

        MlProperties props = new MlProperties(
                new MlProperties.Service("http://localhost:" + port, 200, readTimeoutMs, maxRetries),
                new MlProperties.Breaker(10, 50, 30));
        return new MlClient(rest, breaker, registry, props);
    }

    private MlPredictionRequest request() {
        return new MlPredictionRequest(UUID.randomUUID(), "TRANSFER", "ONLINE",
                new BigDecimal("1500.00"), "MAD", 14, "CHECKING", 400,
                new BigDecimal("8000.00"), 35);
    }

    private void assertFallback(Runnable call, String expectedReason) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(MlUnavailableException.class,
                        e -> assertThat(e.getReason()).isEqualTo(expectedReason));
    }

    // -------------------------------------------------------------- cas nominal

    @Test
    void predict_reponseNormale_renvoieLaPrediction() throws Exception {
        int port = startServer(ex -> reply(ex, 200, VALID_JSON));
        MlClient client = client(port, 500, 1);

        MlPrediction p = client.predict(request(), "corr-1");

        assertThat(p.prediction()).isEqualTo("LEGIT");
        assertThat(p.probability()).isEqualByComparingTo("0.05");
        assertThat(p.uncertainty()).isEqualByComparingTo("0.10");
        assertThat(p.modelVersion()).isEqualTo("v3");
        assertThat(p.inferenceTimeMs()).isEqualTo(12);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(registry.find("fintech.risk.ml.call").tag("outcome", "success")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void predict_ignoreLesChampsInconnusDeLaReponse() throws Exception {
        int port = startServer(ex -> reply(ex, 200, """
                {"prediction":"LEGIT","probability":0.05,"uncertainty":0.10,
                 "modelVersion":"v3","inferenceTimeMs":12,"nouveauChamp":"x"}"""));

        MlPrediction p = client(port, 500, 1).predict(request(), "c");

        assertThat(p.modelVersion()).isEqualTo("v3");
    }

    @Test
    void predict_envoieLeBonChemin_laMethodeEtLEnteteDeCorrelation() throws Exception {
        AtomicReference<String> method = new AtomicReference<>();
        AtomicReference<String> correlation = new AtomicReference<>();
        int port = startServer(ex -> {
            method.set(ex.getRequestMethod());
            correlation.set(ex.getRequestHeaders().getFirst("X-Correlation-Id"));
            reply(ex, 200, VALID_JSON);
        });

        client(port, 500, 1).predict(request(), "corr-123");

        assertThat(method.get()).isEqualTo("POST");
        assertThat(correlation.get()).isEqualTo("corr-123");
    }

    // ------------------------------------------------------------------ lenteur

    @Test
    void predict_serviceTropLent_repliTimeout_etUneReprise() throws Exception {
        int port = startServer(ex -> {
            try {
                Thread.sleep(1500);
                reply(ex, 200, VALID_JSON);
            } catch (InterruptedException | IOException ignored) {
                // le client a abandonné : normal
            }
        });
        MlClient client = client(port, 200, 1);

        assertFallback(() -> client.predict(request(), "c"), "timeout");

        // 1 appel initial + 1 reprise
        await().atMost(java.time.Duration.ofSeconds(2))
                .untilAsserted(() -> assertThat(calls.get()).isEqualTo(2));
        assertThat(registry.find("fintech.risk.ml.fallback").tag("reason", "timeout")
                .counter().count()).isEqualTo(1);
        assertThat(registry.find("fintech.risk.ml.call").tag("outcome", "timeout")
                .timer().count()).isEqualTo(1);
    }

    // ------------------------------------------------------------------- pannes

    @Test
    void predict_erreur503_reessaieUneFois_puisRepli() throws Exception {
        int port = startServer(ex -> reply(ex, 503, "{\"detail\":\"model not loaded\"}"));
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "error");

        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void predict_503puis200_laRepriseReussit() throws Exception {
        int port = startServer(ex -> {
            if (calls.get() == 1) reply(ex, 503, "{\"detail\":\"warming up\"}");
            else reply(ex, 200, VALID_JSON);
        });

        MlPrediction p = client(port, 500, 1).predict(request(), "c");

        assertThat(p.modelVersion()).isEqualTo("v3");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void predict_erreur422_neReessaiePas() throws Exception {
        int port = startServer(ex -> reply(ex, 422, "{\"detail\":\"invalid\"}"));
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "error");

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void predict_serviceArrete_connexionRefusee_repliError() throws Exception {
        int port = startServer(ex -> reply(ex, 200, VALID_JSON));
        server.stop(0);   // le service ML est « en panne »
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "error");
    }

    // -------------------------------------------------------- réponse invalide

    @Test
    void predict_probabiliteHorsBornes_repliInvalidResponse() throws Exception {
        int port = startServer(ex -> reply(ex, 200, """
                {"prediction":"FRAUD","probability":1.2,"uncertainty":0.10,
                 "modelVersion":"v3","inferenceTimeMs":12}"""));
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "invalid_response");

        assertThat(calls.get()).isEqualTo(1);   // une réponse invalide n'est pas rejouée
    }

    @Test
    void predict_versionDeModeleAbsente_repliInvalidResponse() throws Exception {
        int port = startServer(ex -> reply(ex, 200, """
                {"prediction":"LEGIT","probability":0.05,"uncertainty":0.10,
                 "inferenceTimeMs":12}"""));
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "invalid_response");
    }

    @Test
    void predict_incertitudeAbsente_repliInvalidResponse() throws Exception {
        int port = startServer(ex -> reply(ex, 200, """
                {"prediction":"LEGIT","probability":0.05,"modelVersion":"v3"}"""));
        MlClient client = client(port, 500, 1);

        assertFallback(() -> client.predict(request(), "c"), "invalid_response");
    }

    // ------------------------------------------------------------- coupe-circuit

    @Test
    void predict_apres10Echecs_leCircuitS_ouvre_etCoupeLAppelReseau() throws Exception {
        int port = startServer(ex -> reply(ex, 503, "{\"detail\":\"down\"}"));
        MlClient client = client(port, 500, 0);   // pas de reprise : 1 appel réseau = 1 échec

        for (int i = 0; i < 10; i++) {
            assertFallback(() -> client.predict(request(), "c"), "error");
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(calls.get()).isEqualTo(10);

        // 11e appel : repli immédiat, sans toucher le réseau
        assertFallback(() -> client.predict(request(), "c"), "circuit_open");
        assertThat(calls.get()).isEqualTo(10);
        assertThat(registry.find("fintech.risk.ml.fallback").tag("reason", "circuit_open")
                .counter().count()).isEqualTo(1);
    }

    @Test
    void predict_leCircuitResteFerme_sousLeSeuilDEchecs() throws Exception {
        // 4 échecs sur 10 appels = 40 % < 50 % : le circuit ne doit pas s'ouvrir
        int port = startServer(ex -> {
            if (calls.get() <= 4) reply(ex, 503, "{\"detail\":\"down\"}");
            else reply(ex, 200, VALID_JSON);
        });
        MlClient client = client(port, 500, 0);

        for (int i = 0; i < 4; i++) {
            assertFallback(() -> client.predict(request(), "c"), "error");
        }
        for (int i = 0; i < 6; i++) {
            assertThat(client.predict(request(), "c").modelVersion()).isEqualTo("v3");
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }
}