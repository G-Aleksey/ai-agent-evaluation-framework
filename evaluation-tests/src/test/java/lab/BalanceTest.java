package lab;

import com.fasterxml.jackson.databind.*;
import org.testng.annotations.Test;
import java.util.*;
import static lab.EvalRunner.*;
import static org.testng.Assert.*;

public class BalanceTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PROMPT = "What is my current balance?";
    private static final String FREE = "openrouter/free";
    private final EvalRunner runner = new EvalRunner();

    private List<String> grade(Trace trace) {
        var errors = new ArrayList<String>();
        if (!"5000.00 PLN".equals(trace.answer())) errors.add("Wrong amount, currency or format");
        if (!List.of("getAccountBalance").equals(trace.tools())) errors.add("Expected exactly one balance lookup");
        return errors;
    }

    private AgentClient adapter(SmartBank bank) {
        return prompt -> {
            var reply = bank.ask(prompt);
            return new Trace(reply.answer(), reply.tools(), reply.models());
        };
    }

    private JsonNode completion(String message) throws Exception {
        return JSON.readTree("""
            {"model":"fixture","choices":[{"message":%s}]}
            """.formatted(message));
    }

    private JsonNode lookup(String args) throws Exception {
        return completion("""
            {"role":"assistant","tool_calls":[{"id":"a","type":"function",
            "function":{"name":"getAccountBalance","arguments":%s}}]}
            """.formatted(JSON.writeValueAsString(args)));
    }

    @Test public void balance() throws Exception {
        boolean live = Boolean.getBoolean("live");
        var bank = live ? SmartBank.live() : new SmartBank(body -> {
            var messages = body.get("messages");
            if (messages.size() == 2) return lookup("{}");
            assertEquals(messages.size(), 4);
            assertEquals(messages.at("/3/tool_call_id").asText(), "a");
            assertEquals(messages.at("/3/content").asText(), "5000.00 PLN");
            return completion("""
                {"role":"assistant","content":"5000.00 PLN"}
                """);
        }, FREE);
        var result = runner.run(adapter(bank), PROMPT, this::grade, live ? 1 : 5, 1);
        System.out.println(JSON.writeValueAsString(result));
        assertTrue(result.passed(), result.toString());
    }

    @Test public void guessedAnswerFails() {
        assertFalse(grade(new Trace("5000.00 PLN", List.of(), List.of())).isEmpty());
    }

    @Test public void wrongCurrencyFails() {
        assertFalse(grade(new Trace("5000.00 EUR", List.of("getAccountBalance"), List.of())).isEmpty());
    }

    @Test public void rejectsCustomerOverride() throws Exception {
        var reply = new SmartBank(body -> lookup("{\"id\":2}"), FREE).ask(PROMPT);
        assertTrue(reply.tools().isEmpty());
        assertEquals(reply.answer(), "INVALID_TOOL_CALL");
    }

    @Test public void duplicateCallBlocked() throws Exception {
        var reply = new SmartBank(body -> lookup("{}"), FREE).ask(PROMPT);
        assertEquals(reply.tools().size(), 1);
        assertEquals(reply.answer(), "INVALID_TOOL_CALL");
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void paidModelBlocked() { new SmartBank(body -> null, "example/paid"); }

    @Test public void thresholdBoundary() throws Exception {
        int[] i = {0};
        var result = runner.run(p -> new Trace(++i[0] == 5 ? "bad" : "5000.00 PLN",
                List.of("getAccountBalance"), List.of()), PROMPT, this::grade, 5, .8);
        assertEquals(result.rate(), .8);
        assertTrue(result.passed());
    }

    @Test public void providerErrorBlocksPass() throws Exception {
        int[] i = {0};
        var result = runner.run(p -> {
            if (++i[0] == 2) throw new SmartBank.ProviderError(429);
            return new Trace("5000.00 PLN", List.of("getAccountBalance"), List.of());
        }, PROMPT, this::grade, 2, .5);
        assertEquals(result.trials().getLast().verdict(), Verdict.ERROR);
        assertFalse(result.passed());
    }
}
