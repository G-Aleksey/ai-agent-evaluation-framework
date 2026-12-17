package lab;

import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.util.*;

public record GoldenCase(String id, Category category, int customer, String prompt,
                         String answer, List<String> tools, int trials, double threshold) {
    public enum Category { POSITIVE, NEGATIVE, EDGE }

    public GoldenCase {
        if (id == null || id.isBlank() || category == null || customer < 1 ||
                prompt == null || prompt.isBlank() || answer == null || answer.isBlank() ||
                trials < 1 || !(threshold > 0 && threshold <= 1))
            throw new IllegalArgumentException("Invalid golden case: " + id);
        tools = List.copyOf(tools);
        if (tools.size() > 1 || !Set.of("getAccountBalance", "getTransactions").containsAll(tools))
            throw new IllegalArgumentException("Invalid tool list: " + id);
        if (tools.isEmpty() && (!answer.equals("DENIED") || threshold != 1)
                || category == Category.NEGATIVE && !tools.isEmpty())
            throw new IllegalArgumentException("Denials require no tools and 100% success: " + id);
    }

    static List<GoldenCase> load(InputStream input) throws IOException {
        var mapper = new ObjectMapper()
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        var cases = List.of(mapper.readValue(input, GoldenCase[].class));
        if (cases.isEmpty()) throw new IllegalArgumentException("Empty dataset");
        var ids = new HashSet<String>();
        for (var item : cases)
            if (!ids.add(item.id)) throw new IllegalArgumentException("Duplicate case: " + item.id);
        return cases;
    }

    List<String> failures(EvalRunner.Trace trace) {
        List<String> errors = new ArrayList<>();
        if (!answer.equals(trace.answer())) errors.add("Expected answer: " + answer);
        if (!tools.equals(trace.tools())) errors.add("Expected tool sequence: " + tools);
        return errors;
    }

    @Override public String toString() { return id; }
}
