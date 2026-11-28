# Windows version of restore.sh: put the TV back the way it was before disable.ps1, from the state
# recorded at that time - packages that were already disabled stay disabled, Home goes back to the
# component that owned it and the animation scales go back to their recorded values. Pass the same
# list you used with disable.ps1.
#
# Usage: tools\restore.ps1 -TvHost 192.168.1.50 examples\peaq-ai-pont-de\debloat.txt [-Stock stock.launcher.package]
#        tools\restore.ps1 -TvName peaq examples\peaq-ai-pont-de\debloat.txt   # the TV named peaq (tvs\README.md)
param(
    [Parameter(Mandatory = $true, Position = 0)][string]$List,
    [string]$Stock = 'com.google.android.tvlauncher',
    [string]$TvHost = $env:TV_HOST,
    [string]$TvName = $env:TV
)
$ErrorActionPreference = 'Stop'
# Pipe plain UTF-8 to native commands; the default here prepends a BOM that corrupts the first command.
$OutputEncoding = New-Object System.Text.UTF8Encoding $false
$repo = Split-Path -Parent $PSScriptRoot
$List = (Resolve-Path $List).Path
$py = Join-Path $repo 'tools\venv\Scripts\python.exe'
# -TvName <name> (or $env:TV when TV_HOST is not set): the address is the tv_host of tvs\<name>\config.json. A -TvName on the
# command line wins over a TV_HOST left in the shell; tvtarget.py stops with a message for an unknown name.
if ($PSBoundParameters.ContainsKey('TvName') -or (-not $TvHost -and $TvName)) {
    $env:TV = $TvName; $env:TV_HOST = ''
    $TvHost = (& (Join-Path $PSScriptRoot 'venv\Scripts\python.exe') -I (Join-Path $PSScriptRoot 'tvtarget.py'))
    if ($LASTEXITCODE -ne 0 -or -not $TvHost) { exit 1 }
}
if (-not $TvHost) { throw 'pass -TvHost <tv ip>, -TvName <name> or set $env:TV_HOST' }
$env:TV_HOST = $TvHost

# Same as restore.sh: replay the recorded states instead of enabling the whole list, so packages that
# were already disabled stay disabled (https://github.com/Gathin23/cleanyourtv/issues/239). recovery.py reads and validates the list itself, warns
# when no record exists and then falls back to the old behaviour.
$cmds = & $py -I (Join-Path $repo 'tools\recovery.py') --commands $List $Stock
if ($LASTEXITCODE -ne 0) { throw 'no restore plan was built, the TV was not changed' }
$cmds | & $py -I (Join-Path $repo 'tools\tv.py') --batch
