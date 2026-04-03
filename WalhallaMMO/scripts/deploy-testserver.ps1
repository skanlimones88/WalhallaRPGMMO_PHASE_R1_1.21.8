param(
    [string]$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path,
    [string]$TestServerPlugins = "C:\WalhallaMMO-TestServer\plugins",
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
    [switch]$SkipBuild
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

Write-Host "[WalhallaDeploy] Done. Restart test server to load new plugins."
