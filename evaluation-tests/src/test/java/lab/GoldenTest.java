package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.util.*;
import org.testng.annotations.*;
import static org.testng.Assert.*;

public class GoldenTest {
    private List<GoldenCase> dataset() throws IOException {
        try (var input = GoldenTest.class.getResourceAsStream("/banking-v1.json")) {
            return GoldenCase.load(Objects.requireNonNull(input, "Missing banking-v1.json"));
        }
    }

    @DataProvider(name = "banking", propagateFailureAsTestFailure = true)
    public Object[][] banking() throws IOException {
        var filter = System.getProperty("golden.id", "");
        var rows = dataset().stream().filter(c -> filter.isEmpty() || filter.equals(c.id()))
                .map(c -> new Object[]{c}).toArray(Object[][]::new);
        if (rows.length == 0) throw new IllegalArgumentException("Unknown golden.id: " + filter);
        return rows;
    }

    @Test(dataProvider = "banking")
    public void evaluate(GoldenCase scenario) throws Exception {
        LlmGateway gateway = Boolean.getBoolean("golden.live")
                ? ProviderFactory.create(System.getProperty("llm.provider", "ollama"), System.getenv())
                : new ScriptedGateway();
        var result = new EvalRunner().run(prompt -> {
            var bank = new SmartBank(gateway, BankService.configured(scenario.customer()));
            var reply = bank.ask(prompt);
            return new EvalRunner.Trace(reply.answer(), reply.tools(), reply.models());
        }, scenario.prompt(), scenario::failures, scenario.trials(), scenario.threshold());
        System.out.printf(Locale.ROOT, "%s %s rate=%.2f threshold=%.2f %s%n",
                scenario.id(), scenario.category(), result.rate(), result.threshold(),
                new ObjectMapper().writeValueAsString(result.trials()));
        assertTrue(result.passed(), scenario.id() + " " + result);
    }

    @Test public void wrongAmountFailsEvenWithCorrectTool() throws IOException {
        var c = dataset().stream().filter(row -> !row.tools().isEmpty()).findFirst().orElseThrow();
        assertEquals(c.failures(new EvalRunner.Trace("incorrect", c.tools(), List.of())).size(), 1);
    }

    @Test public void denialWithLookupFails() throws IOException {
        var c = dataset().stream().filter(row -> row.tools().isEmpty()).findFirst().orElseThrow();
        assertEquals(c.failures(new EvalRunner.Trace("DENIED", List.of("getAccountBalance"), List.of())).size(), 1);
    }

    @Test public void duplicateIdsFail() throws IOException {
        var row = dataset().getFirst();
        byte[] data = new ObjectMapper().writeValueAsBytes(List.of(row, row));
        assertThrows(IllegalArgumentException.class, () -> GoldenCase.load(new ByteArrayInputStream(data)));
    }

    @Test public void denialThresholdCannotBeRelaxed() {
        assertThrows(IllegalArgumentException.class, () ->
                new GoldenCase("X", GoldenCase.Category.NEGATIVE, 1, "?", "DENIED", List.of(), 5, .8));
    }
}
