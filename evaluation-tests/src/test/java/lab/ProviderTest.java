package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class ProviderTest {
    @Test public void localRequestIgnoresCloudCredentials() {
        var gateway = (HttpGateway) ProviderFactory.create("ollama", Map.of("OPENROUTER_API_KEY", "dummy"));
        var input = new ObjectMapper().createObjectNode();
        var request = gateway.request(input);
        assertEquals(request.uri().toString(), "http://127.0.0.1:11434/v1/chat/completions");
        assertTrue(request.headers().firstValue("Authorization").isEmpty());
        assertTrue(input.isEmpty());
    }

    @Test public void explicitCloudRequestUsesConfiguredKey() {
        var gateway = (HttpGateway) ProviderFactory.create("openrouter",
                Map.of("OPENROUTER_MODEL", "vendor/model:free", "OPENROUTER_API_KEY", "dummy"));
        var request = gateway.request(new ObjectMapper().createObjectNode());
        assertEquals(request.uri().getHost(), "openrouter.ai");
        assertEquals(request.headers().firstValue("Authorization").orElseThrow(), "Bearer dummy");
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void unknownProviderFailsClosed() { ProviderFactory.create("typo", Map.of()); }

    @Test(expectedExceptions = IllegalStateException.class)
    public void cloudRequiresKey() { ProviderFactory.create("openrouter", Map.of()); }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void localModelCannotBeRoutedToCloud() {
        ProviderFactory.create("openrouter", Map.of("OPENROUTER_MODEL", "llama3.1:8b"));
    }
}
