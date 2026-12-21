#Requires -Version 7.2
<#
.SYNOPSIS
Prepare an isolated Windows Gradle home for the Codex ACP process in Heartbeat.
.EXAMPLE
.\Prepare-CodexGradle.ps1 -GradleVersion 9.9.3 -JdkDirectory azul_systems__inc_-21-amd64-windows.2
.NOTES
Run as the current desktop user after Gradle has populated its dependency cache.
The cache is for sandbox builds only. Do not put this path in the system or user PATH.
To disable it, rename the marker in LocalAppData\Heartbeat and restart Heartbeat.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d+(?:\.\d+)?$')][string] $GradleVersion,
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9._-]+$')][string] $JdkDirectory
)
$ErrorActionPreference = 'Stop'
if (!$IsWindows) { throw 'Windows only.' }
$source = Join-Path $env:USERPROFILE '.gradle'
$marker = Join-Path $env:LOCALAPPDATA 'Heartbeat\codex-gradle.txt'
if (Test-Path -LiteralPath $marker) { throw "A cache has already been configured in $marker" }
$modules = Join-Path $source 'caches\modules-2'
$files = Join-Path $modules 'files-2.1'
$wrapper = Join-Path $source "wrapper\dists\gradle-$GradleVersion-bin"
if (!(Test-Path -LiteralPath $wrapper -PathType Container)) { throw "Missing wrapper $wrapper" }
if ($JdkDirectory) {
    $jdk = Join-Path $source "jdks\$JdkDirectory"
    if (!(Test-Path -LiteralPath "$jdk\bin\java.exe")) { throw "Missing Java toolchain $jdk" }
}

# Never stage private user properties, initialization scripts, locks or running daemons.
function Copy-GradleSeed {
    param([string] $From, [string] $To, [string] $Pattern = '*')
    $item = Get-Item -LiteralPath $From -Force
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Unexpected link: $From" }
    foreach ($child in Get-ChildItem -LiteralPath $From -Force) {
        if ($child.Attributes -band [IO.FileAttributes]::ReparsePoint) { continue }
        $target = Join-Path $To $child.Name
        if ($child.PSIsContainer) {
            Copy-GradleSeed $child.FullName $target $Pattern
        } elseif ($child.Name -like $Pattern -and $child.Name -notmatch '\.(lock|lck)$') {
            [void][IO.Directory]::CreateDirectory($To)
            [IO.File]::Copy($child.FullName, $target, $false)
        }
    }
}

# No inherited access for other local users. Codex provisions the sandbox on launch.
$name = 'Heartbeat-Gradle-' + [guid]::NewGuid().ToString('N')
$root = Join-Path $env:ProgramData $name
if (Test-Path -LiteralPath $root) { throw "Cache directory already exists: $root" }
$owner = [Security.Principal.WindowsIdentity]::GetCurrent().User
$acl = [Security.AccessControl.DirectorySecurity]::new()
$acl.SetAccessRuleProtection($true, $false)
$acl.SetOwner($owner)
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
    $owner, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'
))
[IO.FileSystemAclExtensions]::Create([IO.DirectoryInfo]::new($root), $acl)

$cache = Join-Path $root 'gradle'
Copy-GradleSeed $wrapper "$cache\wrapper\dists\gradle-$GradleVersion-bin"
if ($JdkDirectory) { Copy-GradleSeed $jdk "$cache\jdks\$JdkDirectory" }
foreach ($metadata in Get-ChildItem -LiteralPath $modules -Directory -Filter 'metadata-*') {
    Copy-GradleSeed $metadata.FullName (Join-Path "$cache\caches\modules-2" $metadata.Name)
}
Copy-GradleSeed $files "$cache\caches\modules-2\files-2.1" '*.klib'
[void][IO.Directory]::CreateDirectory((Split-Path $marker -Parent))
$handle = [IO.File]::Open($marker, 'CreateNew', 'Write', 'None')
try { $handle.Write([Text.Encoding]::UTF8.GetBytes($name)) } finally { $handle.Dispose() }
Write-Output "Codex Gradle home prepared in $cache. Restart Heartbeat."
