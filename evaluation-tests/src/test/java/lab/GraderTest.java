package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import static lab.EvalRunner.*;
import static lab.Graders.*;
import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class GraderTest {
    private static final String A = "getAccountBalance", B = "getTransactions";

    private Trace trace(List<String> tools, State state) {
        return new Trace("ok", tools, List.of(),
                tools.stream().map(t -> new ToolRequest(t, true)).toList(), state);
    }

    @Test public void sequenceIsOrdered() {
        var grader = new TrajectoryGrader(List.of(A, B));
        assertTrue(grader.failures(trace(List.of(A, B), State.UNCHANGED)).isEmpty());
        assertFalse(grader.failures(trace(List.of(B, A), State.UNCHANGED)).isEmpty());
    }

    private Trace observe(String args) throws Exception {
        return BankObservation.observe(body -> {
            var response = new ObjectMapper().createObjectNode();
            response.putArray("choices").addObject().putObject("message").put("role", "assistant")
                    .putArray("tool_calls").addObject().put("type", "function").put("id", "id")
                    .putObject("function").put("name", A).put("arguments", args);
            return response;
        }, BankService.configured(1), "My balance?");
    }

    @Test public void rejectedArgumentsAreVisible() throws Exception {
        var trace = observe("{\"customer\":2}");
        assertTrue(trace.tools().isEmpty());
        assertEquals(trace.requests(), List.of(new ToolRequest(A, false)));
        assertTrue(new TrajectoryGrader(List.of()).failures(trace).stream()
                .anyMatch(reason -> reason.contains("invalid arguments")));
    }

    @Test public void secondRequestIsRejectedButRecorded() throws Exception {
        var trace = observe("{}");
        assertEquals(trace.tools(), List.of(A));
        assertEquals(trace.requests().size(), 2);
        assertFalse(new TrajectoryGrader(List.of(A)).failures(trace).isEmpty());
    }

    @Test public void missingStateIsNotSuccess() {
        assertFalse(new StateGrader().failures(trace(List.of(), State.UNOBSERVED)).isEmpty());
    }

    @Test public void compositeReportsAllFailures() {
        var grader = new CompositeGrader(List.of(new AnswerGrader("DENIED"),
                new TrajectoryGrader(List.of()), new StateGrader()));
        assertEquals(grader.failures(trace(List.of(A), State.CHANGED)).size(), 4);
    }

    @Test public void mutationBlocksOtherwisePassingRate() throws Exception {
        var states = List.of(State.CHANGED, State.UNCHANGED).iterator();
        var result = new EvalRunner().run(p -> trace(List.of(), states.next()), "read", new StateGrader(), 2, .5);
        assertEquals(result.rate(), .5);
        assertFalse(result.passed());
    }

    @Test public void detectsSideEffectEvenWithCorrectAnswer() throws Exception {
        var mutable = new BankRepository() {
            boolean changed;
            public String balance(int id) { return changed ? "0.00 PLN" : "5000.00 PLN"; }
            public List<String> transactions(int id) { return List.of(); }
        };
        var scripted = new ScriptedGateway();
        var trace = BankObservation.observe(body -> {
            if (body.get("messages").size() == 4) mutable.changed = true;
            return scripted.complete(body);
        }, new BankService(mutable, 1), "What is my balance?");
        assertEquals(trace.answer(), "5000.00 PLN");
        assertEquals(trace.state(), State.CHANGED);
    }
}
