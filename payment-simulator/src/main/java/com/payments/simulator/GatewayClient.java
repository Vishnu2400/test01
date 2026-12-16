package com.payments.simulator;

import com.payments.common.kafka.EventJson;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import org.springframework.stereotype.Component;

/** Talks to the platform through the API gateway, exactly like a merchant would. */
@Component
public class GatewayClient {
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .executor(Executors.newVirtualThreadPerTaskExecutor())
            .build();
    private final String baseUrl;

    public record Response(int status, Map<String, Object> body) {
        /** The payment status, or null for error responses (whose "status" is the HTTP code). */
        public String paymentStatus() {
            return body != null && body.get("status") instanceof String s ? s : null;
        }

        public String id() {
            return body != null && body.get("id") instanceof String s ? s : null;
        }
    }

    public GatewayClient(SimulatorProperties props) {
        this.baseUrl = props.gatewayUrl();
    }

    public Response createPayment(String apiKey, String idempotencyKey, Map<String, Object> body) {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(baseUrl + "/payments"))
                .header("Content-Type", "application/json")
                .header("X-API-Key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(EventJson.write(body)));
        if (idempotencyKey != null) {
            req.header("Idempotency-Key", idempotencyKey);
        }
        return send(req);
    }

    public Response capture(String apiKey, String paymentId) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + "/payments/" + paymentId + "/capture"))
                .header("X-API-Key", apiKey).POST(HttpRequest.BodyPublishers.noBody()));
    }

    public Response refund(String apiKey, String paymentId) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + "/refunds/" + paymentId))
                .header("X-API-Key", apiKey).POST(HttpRequest.BodyPublishers.noBody()));
    }

    @SuppressWarnings("unchecked")
    private Response send(HttpRequest.Builder builder) {
        try {
            HttpResponse<String> r = http.send(builder.timeout(Duration.ofSeconds(20)).build(),
                    HttpResponse.BodyHandlers.ofString());
            Map<String, Object> body = null;
            if (r.body() != null && r.body().startsWith("{")) {
                body = EventJson.read(r.body(), Map.class);
            }
            return new Response(r.statusCode(), body);
        } catch (Exception e) {
            return new Response(-1, Map.of("error", e.toString()));
        }
    }
}
