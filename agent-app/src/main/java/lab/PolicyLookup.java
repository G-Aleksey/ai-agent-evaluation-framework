package lab;

public final class PolicyLookup {
    private PolicyLookup() {}

    public static void main(String[] args) throws Exception {
        var search = new PolicySearch(new OllamaEmbeddings(), Boolean.getBoolean("bank.postgres"));
        for (var hit : search.search(String.join(" ", args), 2)) {
            System.out.printf("[%s] %s%n", hit.chunk().id(), hit.chunk().text());
        }
    }
}
