package lab;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

public final class PolicySearch {
    public record Chunk(String id, String text) {}
    public record Hit(Chunk chunk, double score) {}
    @FunctionalInterface public interface Embedder {
        List<float[]> embed(List<String> inputs) throws Exception;
    }

    private final Embedder embedder;
    private final List<Chunk> chunks;
    private final List<float[]> vectors;
    private final boolean postgres;

    public PolicySearch(Embedder embedder, boolean postgres) throws Exception {
        this.embedder = Objects.requireNonNull(embedder);
        this.postgres = postgres;
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/policies.txt"))) {
            var blocks = new String(input.readAllBytes(), StandardCharsets.UTF_8).strip().split("\\R\\s*\\R");
            var parsed = new ArrayList<Chunk>();
            var ids = new HashSet<String>();
            for (var block : blocks) {
                var parts = block.split("\\R", 2);
                if (parts.length != 2 || !parts[0].matches("\\[[a-z-]+]") || parts[1].isBlank())
                    throw new IllegalStateException("Invalid policy section");
                var id = parts[0].substring(1, parts[0].length() - 1);
                if (!ids.add(id)) throw new IllegalStateException("Duplicate policy section");
                parsed.add(new Chunk(id, parts[1].strip()));
            }
            chunks = List.copyOf(parsed);
        }
        var embedded = embedder.embed(chunks.stream().map(Chunk::text).toList());
        if (embedded.size() != chunks.size()) throw new IllegalStateException("Missing document vectors");
        var normalized = new ArrayList<float[]>();
        for (var vector : embedded) normalized.add(unit(vector, embedded.getFirst().length));
        vectors = List.copyOf(normalized);
    }

    public List<Hit> search(String query, int k) throws Exception {
        if (query == null || query.isBlank() || k < 1) throw new IllegalArgumentException("Expected query and positive k");
        var embedding = embedder.embed(List.of(query));
        if (embedding.size() != 1) throw new IllegalStateException("Expected one query vector");
        var q = unit(embedding.getFirst(), vectors.getFirst().length);
        if (postgres) return searchPostgres(q, k);
        var hits = new ArrayList<Hit>();
        for (int i = 0; i < chunks.size(); i++) {
            double score = 0;
            for (int j = 0; j < q.length; j++) score += (double) q[j] * vectors.get(i)[j];
            hits.add(new Hit(chunks.get(i), score));
        }
        return hits.stream().sorted(Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(hit -> hit.chunk().id())).limit(k).toList();
    }

    private List<Hit> searchPostgres(float[] query, int k) throws SQLException {
        try (var db = JdbcBankRepository.connect(); var ddl = db.createStatement()) {
            db.setAutoCommit(false);
            ddl.execute("CREATE TEMP TABLE policy_vectors (id text PRIMARY KEY, body text, embedding vector) ON COMMIT DROP");
            try (var insert = db.prepareStatement("INSERT INTO policy_vectors VALUES (?, ?, ?::vector)")) {
                for (int i = 0; i < chunks.size(); i++) {
                    insert.setString(1, chunks.get(i).id());
                    insert.setString(2, chunks.get(i).text());
                    insert.setString(3, Arrays.toString(vectors.get(i)));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            try (var select = db.prepareStatement("""
                    SELECT id, body, embedding <=> ?::vector AS distance
                    FROM policy_vectors ORDER BY distance, id LIMIT ?
                    """)) {
                select.setString(1, Arrays.toString(query));
                select.setInt(2, k);
                try (var rows = select.executeQuery()) {
                    var hits = new ArrayList<Hit>();
                    while (rows.next()) hits.add(new Hit(new Chunk(rows.getString(1), rows.getString(2)),
                            1 - rows.getDouble(3)));
                    return List.copyOf(hits);
                }
            }
        }
    }

    private static float[] unit(float[] vector, int dimensions) {
        if (vector.length != dimensions) throw new IllegalArgumentException("Embedding dimension mismatch");
        double squared = 0;
        for (float value : vector) squared += (double) value * value;
        if (!Double.isFinite(squared) || squared == 0) throw new IllegalArgumentException("Invalid embedding norm");
        var result = new float[dimensions];
        for (int i = 0; i < dimensions; i++) result[i] = (float) (vector[i] / Math.sqrt(squared));
        return result;
    }
}
