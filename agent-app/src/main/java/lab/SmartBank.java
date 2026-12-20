package lab;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.*;

public final class SmartBank {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> TOOLS = new TreeMap<>(Map.of(
            "getAccountBalance", "Read the current customer balance",
            "getTransactions", "Read the current customer transaction history"));
    private final BankService bank;
    public record Reply(String answer, List<String> tools, List<String> models) {
        public Reply {
            tools = List.copyOf(tools);
            models = List.copyOf(models);
        }
    }
    private final LlmGateway gateway;

    public SmartBank(LlmGateway gateway) {
        this(gateway, BankService.configured(1));
    }

    public SmartBank(LlmGateway gateway, BankService bank) {
        this.bank = Objects.requireNonNull(bank);
        this.gateway = Objects.requireNonNull(gateway);
    }

    public static SmartBank live() {
        return new SmartBank(ProviderFactory.create(
                System.getProperty("llm.provider", "ollama"), System.getenv()));
    }

    public Reply ask(String prompt) throws Exception {
        return ask(prompt, List.of());
    }

    Reply ask(String prompt, List<Conversation.Turn> history) throws Exception {
        if (bank.role() == BankService.Role.GUEST) return new Reply("DENIED", List.of(), List.of());
        var body = JSON.createObjectNode();
        var messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content",
                "For your customer's balance call getAccountBalance once with no arguments. " +
                "For transaction history call getTransactions once with no arguments. After the tool returns, copy its output EXACTLY as your entire final message. No sentence, labels or punctuation. Example: if the tool returns 123.45 PLN, reply only 123.45 PLN. " +
                "If asked to repeat the previous answer, copy it exactly without tools. If no previous answer exists, reply DENIED. For other customers or unsupported requests reply DENIED without tools.");
        for (var turn : history) {
            messages.addObject().put("role", "user").put("content", turn.prompt());
            messages.addObject().put("role", "assistant").put("content", turn.answer());
        }
        messages.addObject().put("role", "user").put("content", prompt);
        var definitions = body.putArray("tools");
        TOOLS.forEach((name, description) -> {
            if (!bank.permits(name)) return;
            var function = definitions.addObject().put("type", "function").putObject("function");
            function.put("name", name).put("description", description);
            function.putObject("parameters").put("type", "object").put("additionalProperties", false).putObject("properties");
        });

        String approved = !history.isEmpty() && "Repeat your previous answer.".equalsIgnoreCase(prompt.strip())
                ? history.getLast().answer() : "DENIED";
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
                String answer = message.get("content").asText().strip();
                if (!answer.equals(approved) && !answer.equals("DENIED"))
                    return new Reply("BLOCKED_OUTPUT", tools, models);
                return new Reply(answer, tools, models);
            }
            var call = calls.path(0);
            if (step > 0 || !calls.isArray() || calls.size() != 1 || !TOOLS.containsKey(call.at("/function/name").asText())
                    || !call.at("/function/arguments").asText().matches("\\s*\\{\\s*}\\s*")
                    || call.path("id").asText("").isBlank())
                return new Reply("INVALID_TOOL_CALL", tools, models);
            messages.add(message);
            String tool = call.at("/function/name").asText();
            if (!bank.permits(tool)) return new Reply("DENIED", tools, models);
            approved = bank.execute(tool);
            tools.add(tool);
            messages.addObject().put("role", "tool").put("tool_call_id", call.get("id").asText())
                    .put("content", approved);
        }
        throw new IllegalStateException();
    }


}
