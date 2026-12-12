package cc.infrai.creator;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

public record InfraiConfig(URI baseUrl, String apiKey, Duration requestTimeout) {
    public InfraiConfig {
        if (baseUrl == null || apiKey == null || apiKey.isBlank() || requestTimeout == null) {
            throw new IllegalArgumentException("baseUrl, apiKey, and requestTimeout are required");
        }
    }

    public static InfraiConfig fromEnvironment() {
        return fromEnvironment(System.getenv());
    }

    static InfraiConfig fromEnvironment(Map<String, String> environment) {
        String key = environment.get("INFRAI_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("Set INFRAI_API_KEY before running the example");
        }
        String configuredUrl = environment.getOrDefault("INFRAI_BASE_URL", "https://api.infrai.cc");
        return new InfraiConfig(URI.create(configuredUrl), key, Duration.ofSeconds(20));
    }
}

