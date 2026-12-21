package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class LiveGroundedAnswerTest {
    private static final String QUESTION = "How long does delivery of a replacement card take?";

    @Test public void replacementCardDelivery() throws Exception {
        if (!Boolean.getBoolean("rag.answer.live")) throw new org.testng.SkipException("Live RAG is opt-in");
        var generationEnv = modelEnvironment("rag.generator.model");
        var judgeEnv = modelEnvironment("rag.judge.model");
        String generationProvider = System.getProperty("llm.provider", "ollama");
        String judgeProvider = System.getProperty("rag.judge.provider", "ollama");
        var result = new LinkedHashMap<String, Object>();
        result.put("caseId", "LIVE-RAG-01");
        result.put("generatorProvider", generationProvider);
        result.put("judgeProvider", judgeProvider);
        result.put("generatorModel", modelName(generationProvider, generationEnv));
        result.put("judgeModel", modelName(judgeProvider, judgeEnv));
        result.put("backend", Boolean.getBoolean("bank.postgres") ? "pgvector" : "java");
        result.put("status", "ERROR");
        long started = System.nanoTime();
        try {
            var search = new PolicySearch(new OllamaEmbeddings(), Boolean.getBoolean("bank.postgres"));
            var sources = search.search(QUESTION, 2).stream().map(PolicySearch.Hit::chunk).toList();
            result.put("sources", sources.stream().map(PolicySearch.Chunk::id).toList());
            long inferenceStarted = System.nanoTime();
            var answer = new GroundedAnswer(search, ProviderFactory.create(generationProvider, generationEnv),
                    ProviderFactory.create(judgeProvider, judgeEnv)).assess(QUESTION, sources);
            result.put("generationAndJudgeMs", (System.nanoTime() - inferenceStarted) / 1_000_000);
            var claims = answer.map(GroundedAnswer.Result::claims).orElse(List.of());
            result.put("acceptedClaims", claims);
            boolean passed = claims.stream().anyMatch(claim -> claim.source().equals("card-replacement")
                    && claim.text().toLowerCase(Locale.ROOT).matches("(?s).*\\b(five|5) business days\\b.*"));
            result.put("status", passed ? "PASS" : "FAIL");
            assertTrue(passed, "Expected a supported replacement-card claim with five business days");
        } catch (Exception e) {
            result.put("error", e.getClass().getSimpleName());
            result.put("message", Objects.toString(e.getMessage(), ""));
            throw e;
        } finally {
            result.put("totalMs", (System.nanoTime() - started) / 1_000_000);
            var report = Path.of(System.getProperty("rag.answer.report", "target/live-grounded-answer.json"));
            Files.createDirectories(report.toAbsolutePath().getParent());
            new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(report.toFile(), result);
        }
    }

    private static Map<String, String> modelEnvironment(String property) {
        var env = new HashMap<>(System.getenv());
        var model = System.getProperty(property);
        if (model != null) {
            env.put("OLLAMA_CHAT_MODEL", model);
            env.put("OPENROUTER_MODEL", model);
        }
        return env;
    }

    private static String modelName(String provider, Map<String, String> env) {
        return "ollama".equals(provider) ? env.getOrDefault("OLLAMA_CHAT_MODEL", "llama3.1:8b")
                : env.getOrDefault("OPENROUTER_MODEL", "openrouter/free");
    }
}
