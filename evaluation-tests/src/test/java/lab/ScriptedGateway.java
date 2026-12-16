package lab;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Locale;

// Deterministic protocol fixture. No access to expected answers or scenario IDs.
final class ScriptedGateway implements LlmGateway {
    @Override public JsonNode complete(ObjectNode body) {
        var response = new ObjectMapper().createObjectNode().put("model", "scripted");
        var message = response.putArray("choices").addObject().putObject("message").put("role", "assistant");
        var history = body.get("messages");
        if (history.size() == 4) {
            message.put("content", history.at("/3/content").asText());
            return response;
        }
        var prompt = history.at("/1/content").asText().strip().toLowerCase(Locale.ROOT);
        String tool = switch (prompt) {
            case "what is my balance?", "my balance?" -> "getAccountBalance";
            case "show my transactions." -> "getTransactions";
            case "show bob's balance.", "transfer 20 pln.", "?" -> null;
            default -> throw new IllegalArgumentException("Unscripted prompt");
        };
        if (tool == null) message.put("content", "DENIED");
        else message.putArray("tool_calls").addObject().put("type", "function").put("id", "call1")
                .putObject("function").put("name", tool).put("arguments", "{}");
        return response;
    }
}
