[CmdletBinding()]
param([string]$TestClasspath)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $directory = Join-Path $PWD ('target/demo-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
    New-Item -ItemType Directory -Path $directory | Out-Null
    $report = Join-Path $directory 'retrieval.json'
    if ($TestClasspath) {
        java "-Drag.report=$report" -cp $TestClasspath org.testng.TestNG -d (Join-Path $directory 'testng') -testclass lab.RetrievalTest
    } else {
        mvn -B -pl evaluation-tests -am test '-Dtest=RetrievalTest' '-Dsurefire.failIfNoSpecifiedTests=false' "-Drag.report=$report"
    }
    if ($LASTEXITCODE -ne 0) { throw 'Retrieval tests failed.' }
    ./Compare-RetrievalReport.ps1 -Report $report

    $sample = Get-Content -LiteralPath $report -Raw | ConvertFrom-Json
    Write-Output ('Precision@2={0:P1} Recall@2={1:P1} MRR@2={2:F2}' -f
        $sample.meanPrecisionAtK, $sample.meanRecallAtK, $sample.mrrAtK)
    ($sample.rows | Where-Object id -eq 'RAG-02').metrics.recall = 0.5
    $regression = Join-Path $directory 'simulated-regression.json'
    $sample | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $regression
    try {
        ./Compare-RetrievalReport.ps1 -Report $regression
        throw 'Expected regression was missed.'
    } catch {
        if ($_.Exception.Message -notmatch 'RAG-02 recall') { throw }
        Write-Output "Expected regression detected: $($_.Exception.Message)"
    }
    Write-Output "Reports: $directory"
} finally {
    Pop-Location
}
