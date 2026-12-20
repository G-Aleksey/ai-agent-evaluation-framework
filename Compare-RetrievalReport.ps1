param(
    [Parameter(Mandatory)][string]$Report,
    [string]$Baseline = (Join-Path $PSScriptRoot retrieval-baseline.json)
)
$ErrorActionPreference = 'Stop'
$reference = Get-Content -LiteralPath $Baseline -Raw | ConvertFrom-Json -AsHashtable
$current = Get-Content -LiteralPath $Report -Raw | ConvertFrom-Json -AsHashtable
if ($current.dataset -cne $reference.dataset -or
    $current.embeddings -cne $reference.embeddings -or
    $current.backend -cnotin $reference.backends) {
    throw "Incompatible retrieval report: $Report"
}

$metrics = 'precision', 'recall', 'reciprocalRank'
$seen = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
$failures = [System.Collections.Generic.List[string]]::new()
foreach ($row in $current.rows) {
    $id = $row.id
    if ($id -isnot [string] -or !$reference.queries.Contains($id) -or !$seen.Add($id) -or
        $row.k -ne $reference.k) {
        throw "Unexpected or duplicate query ID or mismatched K: $id"
    }
    for ($i = 0; $i -lt $metrics.Count; $i++) {
        $metric = $metrics[$i]
        $actual = $row.metrics[$metric]
        $minimum = $reference.queries[$id][$i]
        if ($actual -isnot [ValueType] -or $actual -is [bool] -or
            ![double]::IsFinite($actual) -or $actual -lt 0 -or $actual -gt 1) {
            throw "Invalid metric $id $metric in $Report"
        }
        if ($actual + 1e-9 -lt $minimum) {
            $failures.Add("$id $metric = $actual (baseline $minimum)")
        }
    }
}
foreach ($id in $reference.queries.Keys) {
    if (!$seen.Contains($id)) { $failures.Add("Missing query $id") }
}
if ($failures.Count -gt 0) { throw ($failures -join [Environment]::NewLine) }
Write-Output "Retrieval baseline passed for $($current.backend) ($($seen.Count) queries, K=$($reference.k))."
