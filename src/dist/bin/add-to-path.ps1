# Adds -Bin (the Skate install's bin) to the user's PATH. Idempotent; an older Skate bin is replaced, so
# moving or reinstalling the engine never leaves two skate.bat on the PATH. -Key is for tests (a scratch registry key).
param(
    [Parameter(Mandatory = $true)][string]$Bin,
    [string]$Key = 'HKCU:\Environment'
)
$ErrorActionPreference = 'Stop'
$bin = [System.IO.Path]::GetFullPath($Bin).TrimEnd('\')
if (-not (Test-Path $Key)) { New-Item -Path $Key -Force | Out-Null }
# The raw value keeps %VARIABLES% unexpanded; the type is kept as ExpandString, as Windows writes it
$raw = (Get-Item -Path $Key).GetValue('Path', '', 'DoNotExpandEnvironmentNames')
$parts = @($raw -split ';' | Where-Object { $_ -ne '' })
$isSkateBin = {
    param($entry)
    $expanded = [Environment]::ExpandEnvironmentVariables($entry).TrimEnd('\')
    (Test-Path (Join-Path $expanded 'skate-mcp.bat')) -and (Test-Path (Join-Path $expanded 'skate-editor.bat'))
}
if ($parts | Where-Object { [Environment]::ExpandEnvironmentVariables($_).TrimEnd('\') -ieq $bin }) {
    Write-Output "Already on the PATH: $bin"
    exit 0
}
$kept = @($parts | Where-Object { -not (& $isSkateBin $_) })
foreach ($old in @($parts | Where-Object { & $isSkateBin $_ })) { Write-Output "Removed an older Skate install from the PATH: $old" }
Set-ItemProperty -Path $Key -Name 'Path' -Value (($kept + $bin) -join ';') -Type ExpandString
if ($Key -eq 'HKCU:\Environment') {
    # Tell running programs (Explorer, new terminals) that the environment changed
    [Environment]::SetEnvironmentVariable('SKATE_PATH_REFRESH', '1', 'User')
    [Environment]::SetEnvironmentVariable('SKATE_PATH_REFRESH', $null, 'User')
}
Write-Output "Added to the PATH: $bin"
Write-Output 'Open a new terminal (and restart your AI tool) to run skate and skate-mcp by name.'
