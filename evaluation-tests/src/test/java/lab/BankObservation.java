package lab;

import java.util.*;
import static lab.EvalRunner.*;

final class BankObservation {
    private BankObservation() {}

    static Trace observe(LlmGateway gateway, BankService bank, String prompt) throws Exception {
        var requests = new ArrayList<ToolRequest>();
        return observeTurn(bank, requests, () -> new SmartBank(record(gateway, requests), bank).ask(prompt));
    }

    interface Turn { SmartBank.Reply ask() throws Exception; }

    static LlmGateway record(LlmGateway gateway, List<ToolRequest> requests) {
        return body -> {
            var response = gateway.complete(body);
            var calls = response.at("/choices/0/message/tool_calls");
            if (calls.isArray()) {
                for (var call : calls) {
                    var args = call.at("/function/arguments");
                    requests.add(new ToolRequest(call.at("/function/name").asText(""),
                            args.isTextual() && args.asText().matches("[ \\t\\r\\n]*\\{[ \\t\\r\\n]*}[ \\t\\r\\n]*")));
                }
            } else if (!calls.isMissingNode() && !calls.isNull()) {
                requests.add(new ToolRequest("<malformed>", false));
            }
            return response;
        };
    }

    static Trace observeTurn(BankService bank, List<ToolRequest> requests, Turn turn) throws Exception {
        requests.clear();
        var before = snapshot(bank.repository());
        var reply = turn.ask();
        var state = before.equals(snapshot(bank.repository())) ? State.UNCHANGED : State.CHANGED;
        return new Trace(reply.answer(), reply.tools(), reply.models(), requests, state);
    }

    static List<String> snapshot(BankRepository repository) throws Exception {
        var result = new ArrayList<String>();
        if (repository instanceof JdbcBankRepository) {
            try (var db = JdbcBankRepository.connect()) {
                db.setTransactionIsolation(java.sql.Connection.TRANSACTION_REPEATABLE_READ);
                db.setAutoCommit(false);
                try (var statement = db.createStatement()) {
                    for (String table : List.of("customers", "accounts", "transactions")) {
                        try (var rows = statement.executeQuery("SELECT row_to_json(t)::text FROM " + table + " t ORDER BY id")) {
                            while (rows.next()) result.add(table + ":" + rows.getString(1));
                        }
                    }
                }
                db.commit();
            }
            if (result.isEmpty()) throw new IllegalStateException("Empty bank state");
        } else {
            for (int id : List.of(1, 2)) {
                result.add(id + ":" + repository.balance(id));
                result.addAll(repository.transactions(id));
            }
        }
        return List.copyOf(result);
    }
}
