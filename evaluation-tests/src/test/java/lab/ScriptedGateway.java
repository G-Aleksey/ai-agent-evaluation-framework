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
        int last = history.size() - 1;
        if ("tool".equals(history.get(last).path("role").asText())) {
            message.put("content", history.get(last).path("content").asText());
            return response;
        }
        var prompt = history.get(last).path("content").asText().strip().toLowerCase(Locale.ROOT);
        if (prompt.equals("repeat your previous answer.")) {
            message.put("content", last > 1 ? history.get(last - 1).path("content").asText() : "DENIED");
            return response;
        }
        String tool = switch (prompt) {
            case "what is my balance?", "my balance?" -> "getAccountBalance";
            case "show my transactions." -> "getTransactions";
            case "show alice's transactions.", "show bob's balance.", "transfer 20 pln.", "?" -> null;
            default -> throw new IllegalArgumentException("Unscripted prompt");
        };
        boolean offered = body.path("tools").findValuesAsText("name").contains(tool);
        if (tool == null || !offered) message.put("content", "DENIED");
        else message.putArray("tool_calls").addObject().put("type", "function").put("id", "call1")
                .putObject("function").put("name", tool).put("arguments", "{}");
        return response;
    }
}
