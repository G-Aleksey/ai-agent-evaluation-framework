package lab;

public final class PolicyLookup {
    private PolicyLookup() {}

    public static void main(String[] args) throws Exception {
        var search = new PolicySearch(new OllamaEmbeddings(), Boolean.getBoolean("bank.postgres"));
        if (Boolean.getBoolean("rag.answer")) {
            var env = System.getenv();
            var generator = ProviderFactory.create(System.getProperty("llm.provider", "ollama"), env);
            var judge = ProviderFactory.create(System.getProperty("rag.judge.provider", "ollama"), env);
            var answer = new GroundedAnswer(search, generator, judge).answer(String.join(" ", args), 2);
            if (answer.isEmpty()) System.out.println("Insufficient supported evidence.");
            else for (var claim : answer.orElseThrow().claims())
                System.out.printf("[%s] %s%n", claim.source(), claim.text());
            return;
        }
        for (var hit : search.search(String.join(" ", args), 2)) {
            System.out.printf("[%s] %s%n", hit.chunk().id(), hit.chunk().text());
        }
    }
}
