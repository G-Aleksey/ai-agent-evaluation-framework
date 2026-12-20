package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.ConcurrentSkipListMap;
import org.testng.annotations.*;
import static org.testng.Assert.*;

public class RetrievalTest {
    record Scenario(String id, String query, int k, Set<String> relevant, String first, String evidence) {
        @Override public String toString() { return id; }
    }

    private record Row(String id, int k, List<String> sources, RetrievalMetrics metrics) {}
    private final Map<String, Row> rows = new ConcurrentSkipListMap<>();
    private PolicySearch search;

    @AfterClass(alwaysRun = true)
    public void writeReport() throws Exception {
        var path = Path.of(System.getProperty("rag.report", "target/retrieval-report.json"));
        Files.createDirectories(path.toAbsolutePath().getParent());
        var measurements = List.copyOf(rows.values());
        var report = new LinkedHashMap<String, Object>();
        report.put("dataset", "retrieval-v1");
        report.put("embeddings", Boolean.getBoolean("rag.live") ? "embeddinggemma" : "fixture");
        report.put("backend", Boolean.getBoolean("bank.postgres") ? "pgvector" : "java");
        report.put("rows", measurements);
        if (!measurements.isEmpty()) {
            var metrics = measurements.stream().map(Row::metrics).toList();
            report.put("meanPrecisionAtK", metrics.stream().mapToDouble(RetrievalMetrics::precision).average().orElseThrow());
            report.put("meanRecallAtK", metrics.stream().mapToDouble(RetrievalMetrics::recall).average().orElseThrow());
            report.put("mrrAtK", RetrievalMetrics.meanReciprocalRank(metrics));
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(path.toFile(), report);
    }

    @BeforeClass public void index() throws Exception {
        PolicySearch.Embedder embedder = Boolean.getBoolean("rag.live") ? new OllamaEmbeddings()
                : texts -> texts.stream().map(RetrievalTest::fixtureVector).toList();
        search = new PolicySearch(embedder, Boolean.getBoolean("bank.postgres"));
    }

    private static float[] fixtureVector(String text) {
        String s = text.toLowerCase(Locale.ROOT);
        return new float[]{s.contains("freeze") ? 1 : 0, s.contains("replacement") ? 1 : 0,
                s.contains("statement") ? 1 : 0, s.contains("transfer") ? 1 : 0,
                s.contains("support") ? 1 : 0};
    }

    @DataProvider(propagateFailureAsTestFailure = true) public Object[][] queries() throws Exception {
        try (var input = getClass().getResourceAsStream("/retrieval-v1.json")) {
            return Arrays.stream(new ObjectMapper().readValue(input, Scenario[].class))
                    .map(row -> new Object[]{row}).toArray(Object[][]::new);
        }
    }

    @Test(dataProvider = "queries") public void retrievesRelevantSources(Scenario row) throws Exception {
        var hits = search.search(row.query(), row.k());
        var ids = hits.stream().map(hit -> hit.chunk().id()).toList();
        var scores = RetrievalMetrics.atK(ids, row.relevant(), row.k());
        rows.put(row.id(), new Row(row.id(), row.k(), ids, scores));
        System.out.printf(Locale.ROOT, "%s sources=%s precision=%.3f recall=%.3f reciprocalRank=%.3f%n",
                row.id(), ids, scores.precision(), scores.recall(), scores.reciprocalRank());
        assertEquals(scores.recall(), 1.0, row.id());
        assertEquals(scores.precision(), (double) row.relevant().size() / row.k(), row.id());
        assertEquals(scores.reciprocalRank(), 1.0, row.id());
        if (row.first() != null) {
            assertEquals(ids.getFirst(), row.first());
            assertTrue(hits.getFirst().chunk().text().contains(row.evidence()));
        }
    }

    @Test public void metricsCountOnlyUniqueRelevantSources() {
        var score = RetrievalMetrics.atK(List.of("other", "a", "a", "b"), Set.of("a", "b"), 3);
        assertEquals(score.precision(), 1.0 / 3);
        assertEquals(score.recall(), .5);
        assertEquals(score.reciprocalRank(), .5);
        assertEquals(RetrievalMetrics.meanReciprocalRank(List.of(score,
                RetrievalMetrics.atK(List.of("other"), Set.of("a"), 1))), .25);
    }
}
