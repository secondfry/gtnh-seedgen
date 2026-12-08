[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$SrgJar,
    [Parameter(Mandatory)][string]$Pack,
    [Parameter(Mandatory)][string]$DhJar,
    [Parameter(Mandatory)][string]$FastutilJar,
    [string]$Jdk = (Split-Path (Split-Path (Get-Command javac.exe).Source)),
    [string]$OutputDirectory = "$PSScriptRoot/build"
)

$ErrorActionPreference = 'Stop'
$tinkers = @(Get-Item -Path "$Pack/mods/TConstruct-*-GTNH.jar")
if ($tinkers.Count -ne 1) { throw 'The GTNH server pack must contain one TConstruct jar.' }
$inputs = @(
    $SrgJar
    "$Pack/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar"
    "$Pack/mods/RWG-alpha-1.5.3.jar"
    $DhJar
    $FastutilJar
    "$Pack/mods/Natura-2.8.25.jar"
    "$Pack/mods/BiomesOPlenty-1.7.10-2.1.0.2308-universal.jar"
    $tinkers[0].FullName
    "$Pack/mods/Thaumcraft-1.7.10-4.2.3.5.jar"
)
$classpath = ($inputs | ForEach-Object { (Get-Item -LiteralPath $_).FullName }) -join [IO.Path]::PathSeparator
$output = (New-Item -ItemType Directory -Force -Path $OutputDirectory).FullName
$classes = (New-Item -ItemType Directory -Path (Join-Path $output ([guid]::NewGuid().ToString('N')))).FullName
$artifact = Join-Path $output 'rwg-rough-experiment-0.9.jar'
$sources = (Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File).FullName
try {
    & "$Jdk/bin/javac.exe" --release 8 -proc:none -cp $classpath -d $classes @sources
    if ($LASTEXITCODE -ne 0) { throw "javac failed ($LASTEXITCODE)" }
    $staged = Join-Path $classes 'compiled.jar'
    & "$Jdk/bin/jar.exe" --create --file $staged --date=2000-01-01T00:00:00Z -C $classes seedgen
    if ($LASTEXITCODE -ne 0) { throw "jar failed ($LASTEXITCODE)" }
    Move-Item -LiteralPath $staged -Destination $artifact -Force
    Write-Output $artifact
} finally {
    if ((Split-Path -Parent $classes) -eq $output) { Remove-Item -LiteralPath $classes -Recurse -Force }
}
