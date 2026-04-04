param(
    [string]$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path,
    [string]$TestServerPlugins = "C:\WalhallaMMO-TestServer\plugins",
    [string]$IntegrationsSource = "",
    [string[]]$Modules = @(
        "WalhallaCore",
        "WalhallaCombat",
        "WalhallaSkills",
        "WalhallaSpells",
        "WalhallaDungeons",
        "WalhallaBosses",
        "WalhallaQuests",
        "WalhallaEvents",
        "WalhallaParty",
        "WalhallaGuilds",
        "WalhallaMarket",
        "WalhallaMenu",
        "WalhallaProfessions",
        "WalhallaWeaponMods",
        "WalhallaWeapons",
        "WalhallaZones",
        "WalhallaVisuals"
    ),
    [switch]$SkipBuild,
    [switch]$SkipIntegrations
)

$ErrorActionPreference = "Stop"

function Resolve-LatestJar {
    param(
        [string]$ModuleTargetPath
    )

    if (-not (Test-Path -LiteralPath $ModuleTargetPath)) {
        return $null
    }

    return Get-ChildItem -LiteralPath $ModuleTargetPath -File -Filter "*.jar" |
        Where-Object { $_.Name -notlike "original-*" } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
}

if (-not (Test-Path -LiteralPath (Join-Path $ProjectRoot "pom.xml"))) {
    throw "No pom.xml found at '$ProjectRoot'."
}

if (-not (Test-Path -LiteralPath $TestServerPlugins)) {
    New-Item -ItemType Directory -Path $TestServerPlugins -Force | Out-Null
}

if ([string]::IsNullOrWhiteSpace($IntegrationsSource)) {
    $IntegrationsSource = Join-Path $ProjectRoot "DEPLOY\integrations"
}

if (-not $SkipBuild) {
    Write-Host "[WalhallaDeploy] Building project from '$ProjectRoot'..."
    Push-Location $ProjectRoot
    try {
        & mvn clean package -q
        if ($LASTEXITCODE -ne 0) {
            throw "Maven build failed with exit code $LASTEXITCODE."
        }
    }
    finally {
        Pop-Location
    }
}
else {
    Write-Host "[WalhallaDeploy] SkipBuild active. Reusing existing target JARs."
}

$copied = @()
$missing = @()

foreach ($module in $Modules) {
    $targetPath = Join-Path $ProjectRoot (Join-Path $module "target")
    $jar = Resolve-LatestJar -ModuleTargetPath $targetPath

    if ($null -eq $jar) {
        $missing += $module
        continue
    }

    $destination = Join-Path $TestServerPlugins $jar.Name
    Copy-Item -LiteralPath $jar.FullName -Destination $destination -Force
    $copied += [PSCustomObject]@{
        Module      = $module
        Jar         = $jar.Name
        CopiedTo    = $destination
        LastWrite   = $jar.LastWriteTime
    }
}

if ($copied.Count -eq 0) {
    throw "No JARs were copied. Check module names and build output."
}

Write-Host ""
Write-Host "[WalhallaDeploy] Copied JARs:"
$copied | Format-Table -AutoSize | Out-String | Write-Host

if ($missing.Count -gt 0) {
    Write-Warning ("[WalhallaDeploy] Modules without deployable JAR: " + ($missing -join ", "))
}

if (-not $SkipIntegrations) {
    if (-not (Test-Path -LiteralPath $IntegrationsSource)) {
        Write-Warning "[WalhallaDeploy] Integrations source not found: $IntegrationsSource"
    } else {
        $resolvedIntegrationsSource = (Resolve-Path -LiteralPath $IntegrationsSource).Path
        $sourceRoot = $resolvedIntegrationsSource.TrimEnd('\', '/')
        if ([string]::IsNullOrWhiteSpace($sourceRoot)) {
            throw "[WalhallaDeploy] Could not resolve integrations source root."
        }

        Write-Host ""
        Write-Host "[WalhallaDeploy] Syncing integration files from '$sourceRoot'..."

        $integrationCopies = @()
        $integrationFiles = Get-ChildItem -LiteralPath $sourceRoot -Recurse -File |
            Where-Object { $_.Extension -notin @(".md", ".txt") }
        foreach ($file in $integrationFiles) {
            $fileFullPath = [System.IO.Path]::GetFullPath($file.FullName)
            $prefix = $sourceRoot + [System.IO.Path]::DirectorySeparatorChar
            if ($fileFullPath.StartsWith($prefix, [System.StringComparison]::OrdinalIgnoreCase)) {
                $relative = $fileFullPath.Substring($prefix.Length)
            } elseif ($fileFullPath.Equals($sourceRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
                $relative = ""
            } else {
                continue
            }
            if ($relative -notmatch '[\\/]') {
                continue
            }
            $destination = Join-Path $TestServerPlugins $relative
            $destinationDir = Split-Path -Parent $destination
            if (-not (Test-Path -LiteralPath $destinationDir)) {
                New-Item -ItemType Directory -Path $destinationDir -Force | Out-Null
            }

            Copy-Item -LiteralPath $file.FullName -Destination $destination -Force
            $integrationCopies += [PSCustomObject]@{
                File     = $relative
                CopiedTo = $destination
            }
        }

        if ($integrationCopies.Count -gt 0) {
            Write-Host "[WalhallaDeploy] Copied integration files:"
            $integrationCopies | Format-Table -AutoSize | Out-String | Write-Host
        } else {
            Write-Host "[WalhallaDeploy] No integration files found under '$IntegrationsSource'."
        }
    }
} else {
    Write-Host "[WalhallaDeploy] SkipIntegrations active."
}

Write-Host "[WalhallaDeploy] Done. Restart test server to load new plugins."
