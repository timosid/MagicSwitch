param([string]$Report,[string]$ExportJson)
$ErrorActionPreference="Stop"
if($Report -and $ExportJson){throw "Specify a helper report or a JSON export, not both"}
if($ExportJson){$ExportJson=(Resolve-Path -LiteralPath $ExportJson).ProviderPath}
Set-Location "$PSScriptRoot/.."
$dir="out/probe-tests"
New-Item -ItemType Directory -Force $dir | Out-Null
javac --release 11 -encoding UTF-8 -d $dir app/probe/Policy.java devices/honor/ALI-NX1/AliNx1.java tests/ProbeTest.java
if($LASTEXITCODE){throw "Probe compilation failed"}
javac --release 11 -encoding UTF-8 -d $dir app/session/Preflight.java tests/SessionPolicyTest.java
if($LASTEXITCODE){throw "Session compilation failed"}
java -cp $dir org.magicswitch.sessionlab.SessionPolicyTest
if($LASTEXITCODE){throw "Session policy failed"}
$extra=@()
if($Report){$extra=@($Report)}
function ConvertTo-ProbeLines([string]$Json) {
    try {$doc=[System.Text.Json.JsonDocument]::Parse($Json)}
    catch {throw "Invalid JSON report"}
    try {
        if($doc.RootElement.ValueKind -ne [System.Text.Json.JsonValueKind]::Object){throw "Expected JSON object"}
        $seen=[Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
        $lines=foreach($p in $doc.RootElement.EnumerateObject()){
            if(!$seen.Add($p.Name) -or $p.Name -cnotmatch '^[a-zA-Z0-9._]+\z' -or
                $p.Value.ValueKind -ne [System.Text.Json.JsonValueKind]::String){
                throw "Invalid or duplicate JSON field"
            }
            $v=$p.Value.GetString()
            if($v -match '[\x00-\x1f\x7f]'){throw "Unexpected control character"}
            "$($p.Name)=$v"
        }
        if($seen.Count -eq 0){throw "Empty object"}
        $lines
    } finally {$doc.Dispose()}
}
if($ExportJson){
    $item=Get-Item -LiteralPath $ExportJson
    if($item.PSIsContainer -or $item.Length -gt 16384){throw "Invalid JSON report size"}
    ConvertTo-ProbeLines ([System.IO.File]::ReadAllText($item.FullName)) |
        java -cp $dir org.magicswitch.probe.ProbeTest --export
}else{
    if((ConvertTo-ProbeLines '{"step":"READY"}') -cne "step=READY"){throw "JSON decoding failed"}
    foreach($bad in '[]','{}','{','{"k":true}','{"k":null}','{"k":{}}','{"k":"1","K":"2"}',
        '{"key":"0","key":"1"}','{"k":"abc\nuid=0"}','{"a=b":"x"}'){
        try {ConvertTo-ProbeLines $bad | Out-Null} catch {continue}
        throw "Unexpected acceptance of malformed export"
    }
    Write-Host "PROBE_JSON_VALIDATION_PASS"
    java -cp $dir org.magicswitch.probe.ProbeTest @extra
}
if($LASTEXITCODE){throw "Probe policy failed"}
