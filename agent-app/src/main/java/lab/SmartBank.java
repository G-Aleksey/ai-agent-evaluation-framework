package lab;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.*;

public final class SmartBank {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOOL = "getAccountBalance";
    public record Reply(String answer, List<String> tools, List<String> models) {
        public Reply {
            tools = List.copyOf(tools);
            models = List.copyOf(models);
        }
    }
    private final LlmGateway gateway;

    public SmartBank(LlmGateway gateway) {
        this.gateway = Objects.requireNonNull(gateway);
    }

    public static SmartBank live() {
        return new SmartBank(ProviderFactory.create(
                System.getProperty("llm.provider", "ollama"), System.getenv()));
    }

    public Reply ask(String prompt) throws Exception {
        var body = JSON.createObjectNode();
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
