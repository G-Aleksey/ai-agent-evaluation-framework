package lab;

import java.util.*;

public final class EvalRunner {
    public enum State { UNOBSERVED, UNCHANGED, CHANGED }
    public record ToolRequest(String name, boolean validArguments) {}
    public record Trace(String answer, List<String> tools, List<String> models,
                        List<ToolRequest> requests, State state) {
        public Trace {
            tools = List.copyOf(tools);
            models = List.copyOf(models);
            requests = List.copyOf(requests);
            Objects.requireNonNull(state);
        }
        public Trace(String answer, List<String> tools, List<String> models) {
            this(answer, tools, models, List.of(), State.UNOBSERVED);
        }
    }
    public interface AgentClient { Trace ask(String prompt) throws Exception; }
    public interface Grader { List<String> failures(Trace trace); }
    public enum Verdict { PASS, FAIL, ERROR }
    public record Trial(Verdict verdict, Trace trace, List<String> reasons, long millis) {}
    public record Result(List<Trial> trials, double threshold) {
        public double rate() {
            return trials.stream().filter(t -> t.verdict == Verdict.PASS).count() / (double) trials.size();
        }
        public boolean passed() {
            return rate() >= threshold && trials.stream().noneMatch(t -> t.verdict == Verdict.ERROR
                    || t.trace.state() == State.CHANGED);
        }
    }

    public Result run(AgentClient client, String prompt, Grader grader, int count, double threshold)
            throws InterruptedException {
        if (count < 1 || !(threshold > 0 && threshold <= 1)) throw new IllegalArgumentException();
        var trials = new ArrayList<Trial>();
        for (int i = 0; i < count; i++) {
            long start = System.nanoTime();
            try {
                var trace = client.ask(prompt);
                var reasons = List.copyOf(grader.failures(trace));
                trials.add(new Trial(reasons.isEmpty() ? Verdict.PASS : Verdict.FAIL,
                        trace, reasons, elapsed(start)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                trials.add(new Trial(Verdict.ERROR, null, List.of(e.getClass().getSimpleName()), elapsed(start)));
            }
        }
        return new Result(List.copyOf(trials), threshold);
    }

    private long elapsed(long start) { return (System.nanoTime() - start) / 1_000_000; }
}
