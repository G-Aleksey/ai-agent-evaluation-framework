package lab;

import java.util.*;

/** One in-memory session owned by the caller. No shared conversation registry. */
public final class Conversation implements AutoCloseable {
    record Turn(String prompt, String answer) {}
    private final UUID id = UUID.randomUUID();
    private final SmartBank agent;
    private final int customer;
    private final int maxTurns;
    private final Deque<Turn> history = new ArrayDeque<>();
    private boolean closed;

    public Conversation(LlmGateway gateway, BankService bank, int maxTurns) {
        if (maxTurns < 1 || maxTurns > 32) throw new IllegalArgumentException("Expected 1..32 turns");
        this.customer = bank.customer();
        this.agent = new SmartBank(gateway, bank);
        this.maxTurns = maxTurns;
    }

    public UUID id() { return id; }

    public synchronized SmartBank.Reply ask(int caller, String prompt) throws Exception {
        if (closed) throw new IllegalStateException("Closed conversation");
        if (caller != customer) throw new SecurityException("Wrong conversation owner");
        if (prompt == null || prompt.isBlank()) throw new IllegalArgumentException("Missing prompt");
        var reply = agent.ask(prompt, List.copyOf(history));
        if (!reply.answer().equals("INVALID_TOOL_CALL") && !reply.answer().equals("BLOCKED_OUTPUT")) {
            history.addLast(new Turn(prompt, reply.answer()));
            if (history.size() > maxTurns) history.removeFirst();
        }
        return reply;
    }

    @Override public synchronized void close() {
        history.clear();
        closed = true;
    }
}
