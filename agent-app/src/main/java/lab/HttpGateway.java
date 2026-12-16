package lab;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.function.Consumer;

final class HttpGateway implements LlmGateway {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final URI endpoint;
    private final Duration timeout;
    private final String key;
    private final Consumer<ObjectNode> configure;

    HttpGateway(URI endpoint, Duration timeout, String key, Consumer<ObjectNode> configure) {
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.key = key;
        this.configure = configure;
    }

    HttpRequest request(ObjectNode input) {
        var body = input.deepCopy();
        configure.accept(body);
        var builder = HttpRequest.newBuilder(endpoint).timeout(timeout)
                .header("Content-Type", "application/json");
        if (key != null) builder.header("Authorization", "Bearer " + key);
        return builder.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
    }

    @Override
    public JsonNode complete(ObjectNode input) throws IOException, InterruptedException {
        var response = client.send(request(input), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new ProviderError(response.statusCode());
        return JSON.readTree(response.body());
    }

    static final class ProviderError extends IOException {
        ProviderError(int status) { super("HTTP " + status); }
    }
}
