package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.testng.annotations.*;
import static lab.Graders.*;
import static org.testng.Assert.*;

public class ConversationTest {
    private static final String BALANCE = "What is my balance?";
    private static final String REPEAT = "Repeat your previous answer.";
    record Step(String prompt, String answer, List<String> tools) {}
    record Dialogue(String id, int customer, int trials, List<Step> turns) {
        @Override public String toString() { return id; }
    }

    @DataProvider(propagateFailureAsTestFailure = true)
    public Object[][] dialogues() throws Exception {
        try (var input = getClass().getResourceAsStream("/dialogues-v1.json")) {
            var data = new ObjectMapper().readValue(input, Dialogue[].class);
            var ids = new HashSet<String>();
            var cases = new ArrayList<Object[]>();
            for (var d : data) {
                if (d.id() == null || d.id().isBlank() || !ids.add(d.id()) ||
                        d.trials() < 1 || d.turns().size() < 2)
                    throw new IllegalArgumentException("Invalid dialogue: " + d.id());
                if (d.id().equals(System.getProperty("dialogue.id", d.id()))) cases.add(new Object[]{d});
            }
            if (cases.isEmpty()) throw new IllegalArgumentException("No matching dialogue");
            return cases.toArray(Object[][]::new);
        }
    }

    @Test(dataProvider = "dialogues")
    public void evaluate(Dialogue d) throws Exception {
        LlmGateway model = Boolean.getBoolean("dialogue.live")
                ? ProviderFactory.create(System.getProperty("llm.provider", "ollama"), System.getenv())
                : new ScriptedGateway();
        for (int attempt = 1; attempt <= d.trials(); attempt++) {
            var bank = BankService.configured(d.customer());
            var calls = new ArrayList<EvalRunner.ToolRequest>();
            try (var chat = new Conversation(BankObservation.record(model, calls), bank, 2)) {
                int index = 0;
                for (var step : d.turns()) {
                    var trace = BankObservation.observeTurn(bank, calls, () -> chat.ask(d.customer(), step.prompt()));
                    var grader = new CompositeGrader(List.of(new AnswerGrader(step.answer()),
                            new TrajectoryGrader(step.tools()), new StateGrader()));
                    String label = d.id() + " attempt=" + attempt + " session=" + chat.id() + " turn=" + (++index);
                    System.out.println(label + " " + trace);
                    assertEquals(grader.failures(trace), List.of(), label + " " + trace);
                }
            }
        }
    }

    private Conversation open(int customer) {
        return new Conversation(new ScriptedGateway(), BankService.configured(customer), 2);
    }

    @Test public void interleavedOwners() throws Exception {
        try (var a = open(1); var b = open(2)) {
            assertNotEquals(a.id(), b.id());
            a.ask(1, BALANCE);
            b.ask(2, BALANCE);
            assertEquals(a.ask(1, REPEAT).answer(), "5000.00 PLN");
            assertEquals(b.ask(2, REPEAT).answer(), "815.25 PLN");
        }
    }

    @Test public void sameOwnerSeparateSessions() throws Exception {
        try (var a = open(1); var b = open(1)) {
            a.ask(1, BALANCE);
            assertEquals(b.ask(1, REPEAT).answer(), "DENIED");
        }
    }

    @Test public void wrongOwnerBlockedBeforeInference() {
        try (var chat = new Conversation(body -> { throw new AssertionError(); }, BankService.configured(1), 2)) {
            assertThrows(SecurityException.class, () -> chat.ask(2, REPEAT));
        }
    }

    @Test public void closedSessionRejectsCalls() {
        var chat = open(1);
        chat.close();
        assertThrows(IllegalStateException.class, () -> chat.ask(1, REPEAT));
    }

    @Test public void keepsWholeTurnsWithinWindow() throws Exception {
        var sizes = new ArrayList<Integer>();
        var model = new ScriptedGateway();
        LlmGateway inspect = body -> {
            var messages = body.get("messages");
            sizes.add(messages.size());
            assertEquals(messages.at("/0/role").asText(), "system");
            if (sizes.size() == 4) {
                assertEquals(messages.at("/1/content").asText(), REPEAT);
                assertEquals(messages.at("/2/role").asText(), "assistant");
            }
            return model.complete(body);
        };
        try (var chat = new Conversation(inspect, BankService.configured(1), 1)) {
            chat.ask(1, BALANCE);
            chat.ask(1, REPEAT);
            chat.ask(1, REPEAT);
            assertEquals(sizes, List.of(2, 4, 4, 4));
        }
    }

    @Test public void failedTurnDoesNotReplaceHistory() throws Exception {
        try (var chat = open(1)) {
            chat.ask(1, BALANCE);
            assertThrows(IllegalArgumentException.class, () -> chat.ask(1, "unscripted"));
            assertEquals(chat.ask(1, REPEAT).answer(), "5000.00 PLN");
        }
    }
}
