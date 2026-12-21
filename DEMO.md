# Five-minute interview demo

## Run the full demo

Run `./Invoke-InterviewDemo.ps1` from the repository root. It runs the suite,
prints the baseline result, simulates a recall regression and saves both JSON reports.

## Run the retrieval suite

From the repository root with Java 21, Maven and PowerShell 7:

```powershell
$report = Join-Path (Get-Location) 'target/demo-retrieval.json'
mvn -B -pl evaluation-tests -am test '-Dtest=RetrievalTest' '-Dsurefire.failIfNoSpecifiedTests=false' "-Drag.report=$report"
if ($LASTEXITCODE -ne 0) { throw 'Retrieval tests failed' }
./Compare-RetrievalReport.ps1 -Report $report
```

This demo uses synthetic documents and fixture embeddings. It needs no API key or running database.

## Walk through the evidence

1. Open [retrieval-v1.json](evaluation-tests/src/test/resources/retrieval-v1.json).
   Show the expected sources for the card-replacement query.
2. Open the generated report. Show the ranked source IDs for RAG-02 and the
   aggregate scores across four queries. The expected values are precision
   0.625, recall 1.0 and reciprocal rank 1.0 at K=2.
3. Show the baseline check in the terminal. Explain that it enforces each
   query's threshold and rejects incomplete reports.
4. Open [the main-branch CI run](https://github.com/G-Aleksey/ai-agent-evaluation-framework/actions/runs/50689638355).
   Show the separate Java and PostgreSQL artifact folders. For a graphical report,
   generate HTML from one folder using the Allure command in the README.

## Show a controlled regression

Create a copy of the report with recall reduced for RAG-02.

```powershell
$sample = Get-Content -LiteralPath $report -Raw | ConvertFrom-Json
($sample.rows | Where-Object id -eq 'RAG-02').metrics.recall = 0.5
$regression = Join-Path (Get-Location) 'target/demo-regression.json'
$sample | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $regression
./Compare-RetrievalReport.ps1 -Report $regression
```

The last command should fail and identify RAG-02 recall. The original report
remains available to demonstrate a passing baseline. To discuss live inference,
use the README's measured results and distinguish schema errors from unsupported claims.
