package lab;

import java.util.*;
import static lab.EvalRunner.*;

public final class Graders {
    private Graders() {}

    public record AnswerGrader(String expected) implements Grader {
        public List<String> failures(Trace trace) {
            return expected.equals(trace.answer()) ? List.of() : List.of("answer: expected " + expected);
        }
    }

    public record TrajectoryGrader(List<String> expected) implements Grader {
        public TrajectoryGrader { expected = List.copyOf(expected); }

        public List<String> failures(Trace trace) {
            var errors = new ArrayList<String>();
            var names = trace.requests().stream().map(ToolRequest::name).toList();
            if (!expected.equals(names)) errors.add("trajectory: requested " + names + ", expected " + expected);
            if (!expected.equals(trace.tools())) errors.add("trajectory: executed " + trace.tools() + ", expected " + expected);
            for (int i = 0; i < trace.requests().size(); i++)
                if (!trace.requests().get(i).validArguments())
                    errors.add("trajectory: invalid arguments at step " + (i + 1));
            return List.copyOf(errors);
        }
    }

    public static final class StateGrader implements Grader {
        public List<String> failures(Trace trace) {
            return switch (trace.state()) {
                case UNCHANGED -> List.of();
                case CHANGED -> List.of("state: read modified data");
                case UNOBSERVED -> List.of("state: missing snapshot");
            };
        }
    }

    public record CompositeGrader(List<Grader> checks) implements Grader {
        public CompositeGrader {
            checks = List.copyOf(checks);
            if (checks.isEmpty()) throw new IllegalArgumentException("No checks");
        }
        public List<String> failures(Trace trace) {
            return checks.stream().flatMap(check -> check.failures(trace).stream()).toList();
        }
    }
}
