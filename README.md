# AI Agent Evaluation Framework

Java 21 · TestNG · Jackson · Ollama · OpenRouter

First milestone: evaluate one read-only SmartBank balance request with synthetic data.
The agent runs in-process. No bank credentials, persistent storage or real transactions.

## Run

Open the root pom.xml in IntelliJ or use Maven 3.9 with JDK 21.
Run `mvn test` for eight tests with simulated completions. Maven needs access to Central on first use.
No API key or inference traffic is needed for this suite.

## Local inference (default live provider)

With Ollama running, check `ollama list`. If missing, install the model with
`ollama pull llama3.1:8b`. Run `mvn test "-Dlive=true"`.
The agent uses the local OpenAI-compatible endpoint at 127.0.0.1:11434,
temperature zero and a four-minute timeout per request. There is no cloud fallback.
The simulated suite remains the default in CI.

## Optional cloud inference

For a cloud smoke test, create a key at https://openrouter.ai/settings/keys.
In PowerShell 7, from the project root:

```powershell
$env:OPENROUTER_API_KEY = Read-Host "OpenRouter key" -MaskInput
try { mvn test "-Dlive=true" "-Dllm.provider=openrouter" } finally { Remove-Item Env:OPENROUTER_API_KEY }
```

Only the balance test switches to live mode. One trial sends at most two requests.
A missing key fails the cloud test. The default openrouter/free route may select
different models per step. Check the models array in the JSON console output.
For repeatable comparisons set OPENROUTER_MODEL to a currently available
vendor/model:free supporting tools. Paid identifiers are rejected. No automatic retries.
Only send synthetic data to providers.

## How to read the test

1. Start with BalanceTest.balance in evaluation-tests. Its adapter converts a bank reply into a generic trace.
2. EvalRunner in evaluation-core runs isolated attempts. Each attempt records a verdict, duration and reasons.
3. SmartBank in agent-app sends a tool definition. Only one call with empty arguments is accepted.
4. The grader independently requires exactly one lookup and the exact answer 5000.00 PLN.
   A correct guess without the tool fails. Provider errors block success regardless of the pass threshold.

The fixture verifies the protocol, not model quality. The strict format is intentional.
The offline smoke case requires 5/5. A separate test exercises the 4/5 threshold.
GitHub Actions runs the offline suite only.

## Next milestones

Add a REST boundary, isolated customer fixtures and state checks, then multi-turn scenarios,
retrieval metrics, Allure reporting and model comparisons. Keep the runner independent of banking logic.
