[CmdletBinding()]
param(
    [string[]]$Targets = @(
        '1.21', '1.21.1', '1.21.2', '1.21.3', '1.21.4', '1.21.5',
        '1.21.6', '1.21.7', '1.21.8', '1.21.9', '1.21.10', '1.21.11', '26.1', '26.1.1', '26.1.2', '26.2', '26.3', '26.4', '26.4.1'
    ),
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$task = if ($SkipTests) { 'assemble' } else { 'build' }
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$wrapper = Join-Path $projectRoot 'gradlew.bat'

foreach ($target in $Targets) {
    Write-Host "==> FabricDash $target ($task)" -ForegroundColor Cyan
    & $wrapper $task "-Pdash_target=$target" --no-configuration-cache --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "FabricDash target $target failed with exit code $LASTEXITCODE."
    }
}

$artifacts = Get-ChildItem (Join-Path $projectRoot 'build\libs') -Filter 'fabricdash-mc*-*.jar' |
    Where-Object { $_.Name -notlike '*-sources.jar' }
$missing = $Targets | Where-Object {
    $target = $_
    -not ($artifacts.Name | Where-Object { $_ -like "fabricdash-mc$target-*.jar" })
}
if ($missing) {
    throw "Build completed but artifacts are missing for: $($missing -join ', ')"
}

Write-Host "Built $($Targets.Count) FabricDash targets successfully." -ForegroundColor Green
