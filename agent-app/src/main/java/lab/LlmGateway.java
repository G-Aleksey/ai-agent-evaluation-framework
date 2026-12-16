package lab;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@FunctionalInterface
public interface LlmGateway {
    JsonNode complete(ObjectNode request) throws Exception;
}
