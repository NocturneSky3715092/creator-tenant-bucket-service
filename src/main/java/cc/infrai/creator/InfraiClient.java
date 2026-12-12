package cc.infrai.creator;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public final class InfraiClient implements CreatorTenantService.Gateway {
    private static final int MAX_ATTEMPTS = 4;
    private final InfraiConfig config;
    private final HttpClient http;

    public InfraiClient(InfraiConfig config) {
        this(config, HttpClient.newBuilder().connectTimeout(config.requestTimeout()).build());
    }

    InfraiClient(InfraiConfig config, HttpClient http) {
        this.config = config;
        this.http = http;
    }

    @Override
    public Map<String, Object> call(String method, String path, Map<String, Object> body) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            HttpRequest request = request(method, path, body);
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                Map<String, Object> envelope = object(Json.read(response.body()), "response envelope");
                if (response.statusCode() == 429 && attempt + 1 < MAX_ATTEMPTS) {
                    pause(retryDelay(response, attempt));
                    continue;
                }
                if (!Boolean.TRUE.equals(envelope.get("ok"))) {
                    Map<String, Object> error = object(envelope.get("error"), "error");
                    throw new InfraiException(String.valueOf(error.get("code")), error, response.statusCode());
                }
                if (response.statusCode() >= 500) {
                    throw new InfraiException("HTTP_" + response.statusCode(), envelope, response.statusCode());
                }
                Object data = envelope.get("data");
                return data == null ? Map.of() : object(data, "data");
            } catch (IOException error) {
                throw new InfraiException("TRANSPORT", Map.of("message", error.getMessage()), 0);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new InfraiException("INTERRUPTED", Map.of("message", "Request interrupted"), 0);
            }
        }
        throw new IllegalStateException("Retry loop exhausted");
    }

    private HttpRequest request(String method, String path, Map<String, Object> body) {
        HttpRequest.BodyPublisher publisher = body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(Json.write(body));
        HttpRequest.Builder builder = HttpRequest.newBuilder(config.baseUrl().resolve(path))
            .timeout(config.requestTimeout())
            .header("Authorization", "Bearer " + config.apiKey())
            .header("Accept", "application/json")
            .method(method, publisher);
        if (body != null) builder.header("Content-Type", "application/json");
        return builder.build();
    }

    private static Duration retryDelay(HttpResponse<?> response, int attempt) {
        String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
        if (retryAfter != null) {
            try { return Duration.ofSeconds(Math.max(1, Long.parseLong(retryAfter))); }
            catch (NumberFormatException ignored) { }
        }
        return Duration.ofMillis(250L * (1L << attempt));
    }

    private static void pause(Duration delay) throws InterruptedException {
        Thread.sleep(delay.toMillis());
    }

    static String segment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value, String label) {
        if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException(label + " must be a JSON object");
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    static List<Object> array(Object value, String label) {
        if (!(value instanceof List<?>)) throw new IllegalArgumentException(label + " must be a JSON array");
        return (List<Object>) value;
    }

    public static final class InfraiException extends RuntimeException {
        private final String code;
        private final Map<String, Object> details;
        private final int statusCode;

        InfraiException(String code, Map<String, Object> details, int statusCode) {
            super(code + ": " + details.getOrDefault("message", "request rejected"));
            this.code = code;
            this.details = Map.copyOf(details);
            this.statusCode = statusCode;
        }

        public String code() { return code; }
        public Map<String, Object> details() { return details; }
        public int statusCode() { return statusCode; }
    }
}

