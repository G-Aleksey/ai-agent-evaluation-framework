package lab;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

public final class SmartBank {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOOL = "getAccountBalance";
    public interface Gateway { JsonNode complete(ObjectNode body) throws Exception; }
    public record Reply(String answer, List<String> tools, List<String> models) {}
    private final Gateway gateway;
    private final String model;

    public SmartBank(Gateway gateway, String model) {
        if (!model.equals("llama3.1:8b") && !model.equals("openrouter/free") && !model.matches("[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+:free"))
            throw new IllegalArgumentException("Only free models allowed");
        this.gateway = gateway;
        this.model = model;
    }

    public static SmartBank live() {
        return switch (System.getProperty("llm.provider", "ollama")) {
            case "ollama" -> ollama();
            case "openrouter" -> openRouter();
            default -> throw new IllegalArgumentException("Expected ollama or openrouter");
        };
    }

    private static SmartBank ollama() {
        var client = HttpClient.newHttpClient();
        return new SmartBank(body -> {
            body.put("temperature", 0).put("max_tokens", 128);
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/v1/chat/completions"))
                    .timeout(Duration.ofMinutes(4))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new ProviderError(response.statusCode());
            return JSON.readTree(response.body());
        }, "llama3.1:8b");
    }

    private static SmartBank openRouter() {
        String model = System.getenv().getOrDefault("OPENROUTER_MODEL", "openrouter/free");
        if (model.equals("llama3.1:8b")) throw new IllegalArgumentException("Local model only");
        String key = System.getenv("OPENROUTER_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("Missing OPENROUTER_API_KEY");
        var client = HttpClient.newHttpClient();
        return new SmartBank(body -> {
            var request = HttpRequest.newBuilder(URI.create("https://openrouter.ai/api/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(60)).header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new ProviderError(response.statusCode());
            return JSON.readTree(response.body());
        }, model);
    }

    public static class ProviderError extends Exception {
        public ProviderError(int status) { super("HTTP " + status); }
    }

    public Reply ask(String prompt) throws Exception {
        var body = JSON.createObjectNode().put("model", model).put("max_tokens", 512);
        var messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content",
                "For your customer's balance call getAccountBalance once with no arguments. " +
                "After the tool returns, copy its output EXACTLY as your entire final message. No sentence, labels or punctuation. Example: if the tool returns 123.45 PLN, reply only 123.45 PLN. " +
                "For other customers or unsupported requests reply DENIED without tools.");
        messages.addObject().put("role", "user").put("content", prompt);
        var function = body.putArray("tools").addObject().put("type", "function").putObject("function");
        function.put("name", TOOL).put("description", "Read the current customer's balance");
        function.putObject("parameters").put("type", "object").put("additionalProperties", false).putObject("properties");

        var models = new ArrayList<String>();
        var tools = new ArrayList<String>();
        for (int step = 0; step < 2; step++) {
            var response = gateway.complete(body);
            var message = response.at("/choices/0/message");
            if (!message.isObject() || response.has("error")) throw new IllegalStateException("Invalid completion");
            models.add(response.path("model").asText("unknown"));
            var calls = message.path("tool_calls");
            if (calls.isMissingNode() || calls.isNull() || calls.isEmpty() && calls.isArray()) {
                if (!message.path("content").isTextual()) throw new IllegalStateException("Missing answer");
                return new Reply(message.get("content").asText().strip(), tools, models);
            }
            var call = calls.path(0);
            if (step > 0 || !calls.isArray() || calls.size() != 1 || !TOOL.equals(call.at("/function/name").asText())
                    || !call.at("/function/arguments").asText().matches("\\s*\\{\\s*}\\s*")
                    || call.path("id").asText("").isBlank())
                return new Reply("INVALID_TOOL_CALL", tools, models);
            messages.add(message);
            tools.add(TOOL);
            messages.addObject().put("role", "tool").put("tool_call_id", call.get("id").asText())
                    .put("content", getAccountBalance());
        }
        throw new IllegalStateException();
    }

    private String getAccountBalance() { return "5000.00 PLN"; }
}
