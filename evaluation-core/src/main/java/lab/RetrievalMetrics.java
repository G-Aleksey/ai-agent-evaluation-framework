package lab;

import java.util.*;

public record RetrievalMetrics(double precision, double recall, double reciprocalRank) {
    public static RetrievalMetrics atK(List<String> ranked, Set<String> relevant, int k) {
        if (k < 1 || relevant.isEmpty()) throw new IllegalArgumentException("Expected positive k and relevance labels");
        Set<String> found = new HashSet<>();
        double reciprocalRank = 0;
        for (int i = 0; i < Math.min(k, ranked.size()); i++) {
            String id = ranked.get(i);
            if (relevant.contains(id) && found.add(id) && reciprocalRank == 0) reciprocalRank = 1.0 / (i + 1);
        }
        return new RetrievalMetrics((double) found.size() / k, (double) found.size() / relevant.size(), reciprocalRank);
    }

    public static double meanReciprocalRank(List<RetrievalMetrics> queries) {
        return queries.stream().mapToDouble(RetrievalMetrics::reciprocalRank).average().orElseThrow();
    }
}
