package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

public final class OllamaEmbeddings implements PolicySearch.Embedder {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @Override public List<float[]> embed(List<String> inputs) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/embed"))
                .timeout(Duration.ofSeconds(90)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("model", "embeddinggemma", "input", inputs, "truncate", false)))).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("Embedding HTTP " + response.statusCode());
        var vectors = json.readTree(response.body()).path("embeddings");
        if (!vectors.isArray() || vectors.size() != inputs.size())
            throw new IllegalStateException("Unexpected embedding count");
        return Arrays.asList(json.treeToValue(vectors, float[][].class));
    }
}
