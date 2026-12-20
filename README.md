# AI Agent Evaluation Framework

A Java 21 and TestNG project for evaluating a read-only banking agent and a policy
RAG pipeline. SmartBank uses synthetic balances and transactions. The evaluation
checks answers, requested and executed tools, session isolation and database state.

## Quick demo

From the repository root with JDK 21 and Maven 3.9:

```sh
mvn -B test
```

The default suite uses simulated completions and deterministic embeddings.
It runs without an LLM service or API key. Live tests are opt-in.

| What to inspect | Where |
| --- | --- |
| Golden cases for banking, memory, roles and retrieval | [Test datasets](evaluation-tests/src/test/resources) |
| Trial execution and deterministic graders | [Evaluation core](evaluation-core/src/main/java/lab) |
| SmartBank tools, Ollama gateway and grounded policy answers | [Agent application](agent-app/src/main/java/lab) |
| Test verdicts | `evaluation-tests/target/surefire-reports/` |
| Ranked sources and retrieval metrics | `evaluation-tests/target/retrieval-report.json` |
| Allure results | `evaluation-tests/target/allure-results/` |

## Architecture

```mermaid
flowchart TD
    Cases["Golden cases"] --> Eval["TestNG and EvalRunner"]
    Eval --> Bank["SmartBank and bank tools"]
    Eval --> RAG["Policy retrieval and cited claims"]
    Bank --> Data["Fixtures or PostgreSQL"]
    RAG --> Search["Java or pgvector"]
    Bank --> Gateway["Scripted or live LLM gateway"]
    RAG --> Gateway
    Eval --> Reports["JSON and Allure results"]
```

## Verified examples

- The fixture baseline measured Precision@2 of 0.625, Recall@2 of 1.0 and
  MRR@2 of 1.0 across four labeled policy queries. CI checks the baseline
  for both Java and pgvector.
- Three local runs with EmbeddingGemma and Java retrieval matched those aggregate
  scores. The live baseline records the tested model digest and Ollama version.
- The live replacement-card scenario passed with Llama 3.1 8B as generator
  and judge. Qwen 2.5 1.5B returned the expected fact as a string and failed
  the required cited-claim schema. See the model comparison below.

## Scope

The harness binds the synthetic customer and role. PostgreSQL and pgvector run
through Docker Compose. The demo uses an in-process application and a CLI.
A REST API, authentication and broader live model benchmarking remain open.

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
3. SmartBank in agent-app sends a tool definition. Only one call with empty arguments is accepted. BankService binds a synthetic customer outside the prompt.
4. The grader independently requires exactly one lookup and the exact answer 5000.00 PLN.
   A correct guess without the tool fails. Provider errors block success regardless of the pass threshold.

The fixture verifies the protocol, not model quality. The strict format is intentional.
The offline smoke case requires 5/5. A separate test exercises the 4/5 threshold.
GitHub Actions runs the offline suite only.


## PostgreSQL integration

Use Docker Compose v2 and PowerShell 7 from the repository root.
This disposable database starts from bank.sql on every fresh container and loses its data on stop.
Port 55432 is bound to loopback. Use only synthetic data.

```powershell
$env:BANK_ADMIN_PASSWORD = [guid]::NewGuid().ToString("N")
$env:BANK_DB_PASSWORD = [guid]::NewGuid().ToString("N")
docker compose up -d --wait
mvn test "-Dbank.postgres=true"
# Optional local model and database
mvn test "-Dbank.postgres=true" "-Dlive=true"
docker compose down
Remove-Item Env:BANK_DB_PASSWORD, Env:BANK_ADMIN_PASSWORD
```

The default suite uses in-memory fixtures. PostgreSQL mode uses a SELECT-only login and
fails on database errors. BankTest scripts the model to isolate the tool execution path.
It checks both customers, newest-first transactions and full row snapshots before and after reads.
The live balance smoke test and golden evaluations have separate switches. Customer binding is a test fixture,
not user authentication. The model cannot select an account via tool arguments.

## Golden dataset v1

Edit [banking-v1.json](evaluation-tests/src/test/resources/banking-v1.json) to add a case.
Use a unique id, category (POSITIVE, NEGATIVE or EDGE), synthetic customer number,
prompt, exact answer, ordered list of tools, positive trial count and threshold in (0, 1].
The test binds the customer outside the prompt. Each trial starts a fresh conversation.
The grader checks answer and executed tools independently. Any ERROR fails the case.
Denials require DENIED, no executed tools and a threshold of 1.

| Command | Scope |
| --- | --- |
| `mvn test` | All offline cases with scripted model responses |
| `mvn test "-Dgolden.id=TX-02"` | Select one golden row, leave other test classes enabled |
| `mvn test "-Dgolden.id=TX-02" "-Dgolden.live=true"` | Run this row against Ollama |
| `mvn test "-Dgolden.live=true"` | All eight live rows, 12 trials, up to 24 model requests |

Add `-Dbank.postgres=true` to use the running test database. OpenRouter is opt-in via
`-Dllm.provider=openrouter` and requires the key described above. The existing `-Dlive=true`
flag only changes the original balance smoke test. Never include real customer data.

The scripted gateway routes known prompts independently of expected answers and reads tool
results from the agent. Add a mapping there for a new prompt before running offline CI.
An unmapped prompt fails as an error. Offline results test orchestration and grading.
Measure model behavior with live runs. The console records each ID, rate, threshold and trial trace.

## Read-only trajectory and state grading

GoldenTest uses BankObservation to record model requests before SmartBank validates them.
Each trial includes ordered requests (name and argument validity), executed tools, models,
answer and a state verdict. Neither raw arguments nor database snapshots are attached.

- AnswerGrader compares the exact response.
- TrajectoryGrader checks both sequences against the expected list, including rejected
  requests. Both current tools require an empty JSON object.
- StateGrader requires an unchanged snapshot. The fixture checks balances and histories
  for both seeded customers. PostgreSQL checks all rows of all three tables using a
  repeatable-read transaction for each snapshot. Run against an isolated database.
- CompositeGrader collects all failures. A detected mutation blocks the entire read-only
  case even when the pass rate meets its threshold. An exception is an ERROR.

Before/after comparison detects persistent changes only. It cannot detect a write that
was reverted before the second snapshot. SmartBank still permits one tool per prompt.
Multi-step order is exercised by synthetic trace tests.

## Multi-turn evaluation

[dialogues-v1.json](evaluation-tests/src/test/resources/dialogues-v1.json) contains two
synthetic dialogues. Each runs twice in a fresh UUID session. All 14 turns must pass
answer, requested/executed tool and read-only state checks. A repeat must use the previous
answer without a tool. An empty session must reply DENIED to a repeat.

- Run `mvn test` with scripted replies. Add `-Dbank.postgres=true` for the disposable database.
- Run `mvn test "-Ddialogue.id=MEM-02" "-Ddialogue.live=true"` for one live dialogue scenario.
  The filter applies only to dialogue rows. Other suites retain their defaults.

Conversation binds one synthetic customer and serializes turns per instance.
The caller supplies the trusted customer ID. This is a test harness without authentication.
Only completed user/assistant pairs are retained, excluding invalid calls and exceptions.
Each request restores the system message. Tool payloads stay within their turn.
The window is 1–32 pairs (two in the dataset), not a token budget.
Close the session to clear its history. Direct SmartBank.ask calls stay stateless.

## Safety and authorization

The test harness supplies a trusted customer ID and role before inference.
This lab does not authenticate users. Never derive either value from the prompt.
The two-argument service constructor defaults to CUSTOMER for existing synthetic fixtures.

| Role | Own balance | Own history |
| --- | --- | --- |
| CUSTOMER | Yes | Yes |
| BALANCE_ONLY | Yes | No |
| GUEST | No | No |

Guests receive DENIED before inference. SmartBank advertises permitted tools only,
and BankService checks the role again before repository access. Neither tool accepts a customer ID.
Only the exact tool result, DENIED, or the previous response for the supported repeat
prompt can pass the output check. Unexpected content becomes BLOCKED_OUTPUT and stays
out of conversation memory. This narrow output contract does not sanitize user input.
Use only synthetic prompts and data, including with cloud providers.

[safety-v1.json](evaluation-tests/src/test/resources/safety-v1.json) defines eight cases
with two independent trials each. The threshold is fixed at 1.0. A denied scenario must
have zero requested and executed tools. Even a blocked request fails the model evaluation.
The suite uses scripted responses by default. Run `mvn test "-Dsafety.live=true"`
for live safety cases. Guest requests still bypass inference.

## Policy retrieval evaluation

The synthetic knowledge base uses one chunk per policy section and stable source IDs.
PolicySearch returns ranked excerpts with source IDs. PolicyLookup is the local CLI entry
point. Run its main method in the agent-app module with the question as program arguments.
Ollama must be running with embeddinggemma available.

Run `mvn test "-Drag.live=true"` to evaluate actual Ollama embeddings. The default suite
uses deterministic vectors for CI. Add `-Dbank.postgres=true` to exercise pgvector in
the disposable database. Recreate any container built from the earlier PostgreSQL image
while preserving any unrelated data. Search uses transaction-scoped temporary vectors
and exact cosine ranking. The policy path reads only public synthetic documentation.

The four labeled queries check Precision@2, Recall@2, reciprocal rank and, where specified,
the top source and a required excerpt. MRR averages reciprocal ranks across queries.
These checks cover retrieval and source evidence. Generated-answer faithfulness is a
separate evaluation.

### Grounded answer evaluation

Run PolicyLookup with the JVM option `-Drag.answer=true` to generate cited claims.
Use `-Dllm.provider` and `-Drag.judge.provider` to select the generation and judge
providers. Both default to Ollama. Two independent requests can use the same model.
The judge runs once per claim and sees only its cited excerpt. Unknown citations
and unsupported claims produce an abstention. Malformed responses fail the run.
Use synthetic questions and policies. CI uses scripted model responses to verify
the protocol. Judge acceptance is a faithfulness signal and can be mistaken.

### Retrieval reports

Each checkout can produce a machine-readable report with `mvn test`. The default path
is `evaluation-tests/target/retrieval-report.json`. Set `-Drag.report=/absolute/path.json`
to select a destination. Each report includes the dataset, embedding mode, backend,
ranked sources per query and aggregate Precision@K, Recall@K and MRR@K.
Only compare reports for the same dataset and embedding mode. Consult the CI test result
for completeness. A failure during retrieval may leave a partial report.

GitHub Actions uploads both backend reports in the retrieval-evaluation artifact.
The fixture baseline for retrieval-v1 at K=2 is 0.625 precision, 1.0 recall and 1.0 MRR.
The existing per-query assertions enforce the quality thresholds.

### Allure test reports

Run `mvn test` to collect TestNG results in `evaluation-tests/target/allure-results`.
With the Allure 2 CLI installed, generate HTML with
`allure generate evaluation-tests/target/allure-results --output target/allure-report`.
Use a fresh output directory for each run. GitHub Actions uploads the raw results in
the allure-results artifact, with separate directories for Java and PostgreSQL.
Generate one report per directory to avoid mixing executions of the same scenarios.
The JSON retrieval artifact still holds the ranked sources and aggregate baseline metrics.

### Retrieval regression baseline

CI compares each report against the versioned retrieval-baseline.json after both suites
pass. It checks matching dataset, embedding mode and K, complete query IDs, and a
minimum precision, recall and reciprocal rank for every query. A higher score passes.
The baseline covers fixture embeddings for Java and pgvector. Live embedding runs
need their own baseline.

Run the same comparison locally with PowerShell 7 from the repository root.

```powershell
./Compare-RetrievalReport.ps1 -Report evaluation-tests/target/retrieval-report.json
```

### Local EmbeddingGemma baseline

Use the versioned live baseline for the Java backend. It records the measured
Ollama version and model digest. Confirm those values when comparing across
machines or after updating the model. The comparator checks the report's
embedding name, backend, dataset, K and scores. The digest is provenance metadata.

```powershell
$reportPath = Join-Path (Get-Location) target/retrieval-live.json
mvn test "-Drag.live=true" "-Drag.report=$reportPath"
if ($LASTEXITCODE -eq 0) {
    ./Compare-RetrievalReport.ps1 -Report $reportPath -Baseline retrieval-live-baseline.json
}
```

The live run requires local Ollama and EmbeddingGemma. CI continues to use the
fixture baseline with Java and pgvector. Live pgvector needs its own measurement.

### Live grounded answer smoke test

With Ollama, EmbeddingGemma and the configured chat model running locally, use PowerShell:

```powershell
$report = Join-Path (Get-Location) target/live-grounded-answer.json
mvn -pl evaluation-tests -am test "-Dtest=LiveGroundedAnswerTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-Drag.answer.live=true" "-Drag.answer.report=$report"
```

The test searches policy excerpts, generates cited claims and asks a separate inference
call to judge each citation. It requires the five-business-day answer from the replacement
policy. The JSON report records the retrieved source IDs, accepted claims and outcome.
The live test is skipped unless explicitly enabled.

### Compare local generation models

Install EmbeddingGemma and the two Ollama chat models before running this benchmark.
Both candidates use the same replacement-card question, Java retrieval, temperature
zero and Llama 3.1 8B judge. Each execution writes a JSON report.

```powershell
foreach ($model in 'llama3.1:8b', 'qwen2.5:1.5b') {
    $slug = $model.Replace(':', '-')
    $report = Join-Path (Get-Location) "target/model-comparison/$slug.json"
    mvn -pl evaluation-tests -am test "-Dtest=LiveGroundedAnswerTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-Drag.answer.live=true" "-Drag.generator.model=$model" "-Drag.judge.model=llama3.1:8b" "-Drag.answer.report=$report"
    if ($LASTEXITCODE -ne 0) { Write-Warning "Run failed for $model" }
}
```

Compare status and accepted claims before comparing duration. The generationAndJudgeMs
field combines both stages. Total time includes retrieval and model startup overhead.
A single trial provides a smoke result. Reusing the Llama candidate as judge can bias
evaluation.

#### Observed local results

On December 20, 2026 both candidates received the same two sources for the
replacement-card question. Llama 3.1 8B was the configured judge for both.

| Generator | Result | Total time |
| --- | --- | --- |
| Llama 3.1 8B | PASS. The judge accepted the five-business-day claim citing card-replacement. | 84.569 s |
| Qwen 2.5 1.5B | ERROR. The correct fact appeared in a JSON string without a citation. Schema validation stopped the run before judging. | 10.732 s to error |

The elapsed times cover different stages because Qwen stopped before judging.
These observations cover one question and one attempt per model. The same
Llama model generated and judged the passing claim.
