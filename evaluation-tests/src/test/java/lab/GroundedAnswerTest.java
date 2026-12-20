package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class GroundedAnswerTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private LlmGateway output(String value) {
        return request -> {
            var response = JSON.createObjectNode();
            response.putArray("choices").addObject().putObject("message").put("content", value);
            return response;
        };
    }

    private GroundedAnswer service(String claims, LlmGateway judge) throws Exception {
        var search = new PolicySearch(inputs -> inputs.stream()
                .map(t -> new float[]{t.toLowerCase(Locale.ROOT).contains("replacement") ? 1 : 0, 1})
                .toList(), Boolean.getBoolean("bank.postgres"));
        return new GroundedAnswer(search, output(claims), judge);
    }

    private static final String QUERY = "How long does a replacement card take?";
    private static final String VALID = """
            [{"text":"Delivery takes five business days.","source":"card-replacement"}]
            """;

    @Test public void acceptsSupportedClaimWithRetrievedCitation() throws Exception {
        var result = service(VALID, request -> {
            var data = JSON.readTree(request.at("/messages/1/content").asText());
            assertEquals(data.path("claim").asText(), "Delivery takes five business days.");
            assertTrue(data.path("excerpt").asText().contains("Delivery takes five business days."));
            return output("SUPPORTED").complete(request);
        }).answer(QUERY, 1).orElseThrow();
        assertEquals(result.claims().getFirst().source(), "card-replacement");
    }

    @Test public void rejectsCitationOutsideRetrievedSet() throws Exception {
        assertTrue(service(VALID.replace("card-replacement", "support"), request -> {
            throw new AssertionError("Judge should not run");
        }).answer(QUERY, 1).isEmpty());
    }

    @Test public void rejectsContradictionEvenWithValidCitation() throws Exception {
        assertTrue(service(VALID.replace("five", "two"), output("UNSUPPORTED")).answer(QUERY, 1).isEmpty());
    }

    @Test public void preservesAbstention() throws Exception {
        assertTrue(service("[]", request -> { throw new AssertionError(); }).answer(QUERY, 1).isEmpty());
    }

    @Test public void invalidJudgeOutputFailsClosed() throws Exception {
        var service = service(VALID, output("SUPPORTED with caveats"));
        assertThrows(IllegalStateException.class, () -> service.answer(QUERY, 1));
    }

    @Test public void acceptsSingleJsonMarkdownBlock() throws Exception {
        for (String language : List.of("json", "JSON", "")) {
            assertTrue(service("```" + language + "\n" + VALID.strip() + "\n```", output("SUPPORTED"))
                    .answer(QUERY, 1).isPresent());
        }
    }

    @Test public void malformedClaimsFailClosed() throws Exception {
        var service = service(VALID + " extra", request -> { throw new AssertionError(); });
        assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class, () -> service.answer(QUERY, 1));
    }
}
