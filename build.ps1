param(
    [string]$MinecraftHome = "$env:APPDATA\.minecraft",
    [string]$Instance = '26.3'
)

$ErrorActionPreference = 'Stop'
$InstancePath = Join-Path $MinecraftHome "versions\$Instance"
$Metadata = Get-Content -Raw -LiteralPath (Join-Path $InstancePath "$Instance.json") | ConvertFrom-Json
$JavaBin = Split-Path (Get-Command java).Source
$Workspace = $PSScriptRoot
$BuildPath = Join-Path $Workspace 'build'
$Classes = Join-Path $BuildPath 'classes'
$ModVersion = (Get-Content -Raw -LiteralPath (Join-Path $Workspace 'resources/fabric.mod.json') | ConvertFrom-Json).version
$Output = Join-Path $BuildPath "StarChaser-fabric-26.3-$ModVersion.jar"

$Libraries = foreach ($Library in $Metadata.libraries) {
    if ($Library.rules) {
        $allowed = $false
        foreach ($Rule in $Library.rules) {
            if (!$Rule.os -or $Rule.os.name -eq 'windows' -and (!$Rule.os.arch -or $Rule.os.arch -eq 'amd64')) {
                $allowed = $Rule.action -eq 'allow'
            }
        }
        if (!$allowed) { continue }
    }
    $relative = $Library.downloads.artifact.path
    if (!$relative) {
        $group, $name, $version, $classifier = $Library.name.Split(':')
        $suffix = if ($classifier) { "-$classifier" } else { '' }
        $relative = "$($group.Replace('.', '/'))/$name/$version/$name-$version$suffix.jar"
    }
    $absolute = Join-Path $MinecraftHome "libraries\$relative"
    if (Test-Path -LiteralPath $absolute -PathType Leaf) { $absolute }
}

$CompatLibraries = Get-ChildItem -LiteralPath (Join-Path $InstancePath 'mods') -File |
    Where-Object { $_.Name -match '^(tweakeroo|malilib)-fabric-26\.3-.*\.jar$' } |
    ForEach-Object FullName
$ClassPath = (@((Join-Path $InstancePath "$Instance.jar")) + @($Libraries)) -join ';'
$CompileClassPath = (@($ClassPath) + @($CompatLibraries)) -join ';'
New-Item -ItemType Directory -Force -Path $Classes | Out-Null
$Sources = Get-ChildItem -LiteralPath (Join-Path $Workspace 'src') -Recurse -Filter '*.java' | ForEach-Object FullName
& (Join-Path $JavaBin 'javac.exe') -encoding UTF-8 --release 25 -proc:none -classpath $CompileClassPath -d $Classes @Sources
if ($LASTEXITCODE) { throw 'Java compilation failed.' }
& (Join-Path $JavaBin 'jar.exe') --create --file $Output -C $Classes . -C (Join-Path $Workspace 'resources') .
if ($LASTEXITCODE) { throw 'JAR packaging failed.' }
[pscustomobject]@{ Path = $Output; MinecraftHome = $MinecraftHome; ClassPath = $ClassPath; CompileClassPath = $CompileClassPath; JavaBin = $JavaBin; Metadata = $Metadata }

