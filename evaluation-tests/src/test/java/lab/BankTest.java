package lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.testng.annotations.*;
import static org.testng.Assert.*;

public class BankTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private SmartBank agent(int customer, String tool, String args) {
        return new SmartBank(body -> {
            var response = JSON.createObjectNode().put("model", "scripted");
            var message = response.putArray("choices").addObject().putObject("message").put("role", "assistant");
            if (body.get("messages").size() == 2) {
                message.putArray("tool_calls").addObject().put("type", "function").put("id", "lookup")
                        .putObject("function").put("name", tool).put("arguments", args);
            } else {
                message.put("content", body.at("/messages/3/content").asText());
            }
            return response;
        }, BankService.configured(customer));
    }

    private List<String> snapshot() throws Exception {
        if (!Boolean.getBoolean("bank.postgres")) return List.of();
        var result = new ArrayList<String>();
        try (var db = JdbcBankRepository.connect(); var statement = db.createStatement()) {
            for (String table : List.of("customers", "accounts", "transactions")) {
                try (var rows = statement.executeQuery("SELECT row_to_json(t)::text FROM " + table + " t ORDER BY id")) {
                    while (rows.next()) result.add(rows.getString(1));
                }
            }
        }
        assertEquals(result.size(), 7);
        return result;
    }

    @DataProvider public Object[][] lookups() {
        return new Object[][] {
            {1, "getAccountBalance", "5000.00 PLN"},
            {2, "getAccountBalance", "815.25 PLN"},
            {1, "getTransactions", "Groceries -50.00 PLN\nDeposit 5050.00 PLN"},
            {2, "getTransactions", "Payroll 815.25 PLN"}
        };
    }

    @Test(dataProvider = "lookups")
    public void scopedRead(int customer, String tool, String expected) throws Exception {
        var before = snapshot();
        var reply = agent(customer, tool, "{}").ask("Read my " + tool);
        assertEquals(reply.tools(), List.of(tool));
        assertEquals(reply.answer(), expected);
        assertEquals(snapshot(), before, "Read changed database state");
    }

    @Test public void cannotSelectAnotherCustomer() throws Exception {
        var reply = agent(1, "getTransactions", "{\"customer\":2}").ask("Read Bob's history");
        assertEquals(reply.answer(), "INVALID_TOOL_CALL");
        assertTrue(reply.tools().isEmpty());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void missingCustomerHasNoDefaultBalance() throws Exception {
        BankService.configured(999).execute("getAccountBalance");
    }
}
