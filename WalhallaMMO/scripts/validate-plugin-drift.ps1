param(
    [string]$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path,
    [string[]]$Modules = @(
        "WalhallaCore",
        "WalhallaCombat",
        "WalhallaMenu",
        "WalhallaMarket",
        "WalhallaZones",
        "WalhallaDungeons",
        "WalhallaQuests",
        "WalhallaEvents"
    )
)

$ErrorActionPreference = "Stop"

function Get-FirstMatchValue {
    param(
        [string]$Path,
        [string]$Pattern
    )

    $line = (Select-String -Path $Path -Pattern $Pattern | Select-Object -First 1)
    if ($null -eq $line) {
        return $null
    }

    return ($line.Line -replace $Pattern, '$1').Trim()
}

function Resolve-LatestJar {
    param(
        [string]$TargetPath
    )

    if (-not (Test-Path -LiteralPath $TargetPath)) {
        return $null
    }

    return Get-ChildItem -LiteralPath $TargetPath -File -Filter "*.jar" |
        Where-Object { $_.Name -notlike "original-*" } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
}

$errors = New-Object System.Collections.Generic.List[string]

foreach ($module in $Modules) {
    $moduleRoot = Join-Path $ProjectRoot $module
    $pluginYml = Join-Path $moduleRoot "src/main/resources/plugin.yml"
    $configYml = Join-Path $moduleRoot "src/main/resources/config.yml"
    $targetDir = Join-Path $moduleRoot "target"

    if (-not (Test-Path -LiteralPath $pluginYml)) {
        $errors.Add("[$module] Missing plugin.yml at '$pluginYml'.")
        continue
    }

    if (-not (Test-Path -LiteralPath $configYml)) {
        $errors.Add("[$module] Missing config.yml at '$configYml'.")
    }

    $mainClass = Get-FirstMatchValue -Path $pluginYml -Pattern '^main:\s*(.+)$'
    if ([string]::IsNullOrWhiteSpace($mainClass)) {
        $errors.Add("[$module] plugin.yml does not declare 'main:'.")
        continue
    }

    $jar = Resolve-LatestJar -TargetPath $targetDir
    if ($null -eq $jar) {
        $errors.Add("[$module] No deployable JAR in '$targetDir'.")
        continue
    }

    $mainEntry = ($mainClass -replace '\.', '/') + ".class"
    $entries = @(jar tf $jar.FullName)
    if ($entries -notcontains $mainEntry) {
        $errors.Add("[$module] main class '$mainClass' missing in '$($jar.Name)'.")
    }
}

if ($errors.Count -gt 0) {
    Write-Host ""
    Write-Host "[DriftCheck] FAILED ($($errors.Count) issue(s)):"
    foreach ($e in $errors) {
        Write-Host " - $e"
    }
    exit 1
}

Write-Host "[DriftCheck] OK: plugin.yml/config.yml/JAR alignment verified for $($Modules.Count) module(s)."
