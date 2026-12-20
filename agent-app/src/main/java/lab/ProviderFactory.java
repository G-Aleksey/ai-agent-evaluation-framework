package lab;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

public final class ProviderFactory {
    private ProviderFactory() {}

    public static LlmGateway create(String provider, Map<String, String> env) {
        return switch (provider) {
            case "ollama" -> ollama(env.getOrDefault("OLLAMA_CHAT_MODEL", "llama3.1:8b"));
            case "openrouter" -> openRouter(env);
            default -> throw new IllegalArgumentException("Expected ollama or openrouter");
        };
    }

    private static LlmGateway ollama(String model) {
        if (model.isBlank() || model.endsWith("-cloud") || model.endsWith(":cloud"))
            throw new IllegalArgumentException("Expected a local Ollama model");
        return new HttpGateway(
                    URI.create("http://127.0.0.1:11434/v1/chat/completions"),
                    Duration.ofMinutes(4), null,
                    body -> body.put("model", model).put("temperature", 0).put("max_tokens", 128));
    }

    private static LlmGateway openRouter(Map<String, String> env) {
        String model = env.getOrDefault("OPENROUTER_MODEL", "openrouter/free");
        if (!model.equals("openrouter/free") && !model.matches("[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+:free"))
            throw new IllegalArgumentException("Only free OpenRouter models allowed");
        String key = env.get("OPENROUTER_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("Missing OPENROUTER_API_KEY");
        return new HttpGateway(URI.create("https://openrouter.ai/api/v1/chat/completions"),
                Duration.ofSeconds(60), key, body -> body.put("model", model).put("max_tokens", 512));
    }
}
