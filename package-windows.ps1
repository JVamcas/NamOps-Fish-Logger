[CmdletBinding()]
param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$MavenRepository = (Join-Path $env:USERPROFILE '.m2/repository'),
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'
if (!$JavaHome) {
    $JavaHome = Split-Path -Parent (Split-Path -Parent (Get-Command java.exe).Source)
}
$runtime = Join-Path $JavaHome 'jre'
if (!(Test-Path -LiteralPath (Join-Path $runtime 'lib/ext/jfxrt.jar'))) {
    throw 'Set -JavaHome to a 64-bit Java 8 JDK that includes JavaFX.'
}

Push-Location -LiteralPath $PSScriptRoot
try {
    $mavenArgs = @("-Dmaven.repo.local=$MavenRepository", 'package')
    if ($Offline) { $mavenArgs = @('-o') + $mavenArgs }
    & mvn @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw 'Maven packaging failed.' }

    [xml]$pom = Get-Content -Raw -LiteralPath 'pom.xml'
    $jar = "target/$($pom.project.artifactId)-$($pom.project.version)-jar-with-dependencies.jar"
    $name = 'NamOps-Fish-Logger-Windows-x64'
    $bundle = New-Item -ItemType Directory -Path "target/$name" -Force
    $bundleRuntime = New-Item -ItemType Directory -Path (Join-Path $bundle.FullName 'runtime') -Force
    Get-ChildItem -LiteralPath $runtime -Force | Copy-Item -Destination $bundleRuntime.FullName -Recurse -Force
    foreach ($license in 'OPENJFX_LICENSE', 'OPENJFX_THIRD_PARTY_README') {
        $licensePath = Join-Path $JavaHome $license
        if (Test-Path -LiteralPath $licensePath) {
            Copy-Item -LiteralPath $licensePath -Destination $bundleRuntime.FullName -Force
        }
    }
    Copy-Item -LiteralPath $jar -Destination (Join-Path $bundle.FullName 'app.jar') -Force

    $sourcePath = Join-Path (Resolve-Path 'target').Path 'PackageLauncher.cs'
    @'
using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Forms;

internal static class Launcher
{
    [STAThread]
    private static int Main()
    {
        string directory = AppDomain.CurrentDomain.BaseDirectory;
        string java = Path.Combine(directory, @"runtime\bin\javaw.exe");
        string jar = Path.Combine(directory, "app.jar");
        try
        {
            if (!File.Exists(java) || !File.Exists(jar))
                throw new FileNotFoundException("Extract the full Windows ZIP and run the EXE from the extracted folder.");

            using (Process app = Process.Start(new ProcessStartInfo(java, "-jar \"" + jar + "\"")
            {
                WorkingDirectory = directory,
                UseShellExecute = false
            }))
            {
                app.WaitForExit();
                return app.ExitCode;
            }
        }
        catch (Exception error)
        {
            MessageBox.Show(error.Message, "NamOps Fish Logger", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
'@ | Set-Content -Encoding ascii -LiteralPath $sourcePath

    $compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
    $exe = Join-Path $bundle.FullName 'NamOps-Fish-Logger.exe'
    $icon = (Resolve-Path 'src/main/resources/style/images/client/seaNamLogo.ico').Path
    & $compiler /nologo /target:winexe /platform:x64 /reference:System.Windows.Forms.dll "/win32icon:$icon" "/out:$exe" $sourcePath
    if ($LASTEXITCODE -ne 0) { throw 'Windows launcher compilation failed.' }

    $zip = Join-Path $bundle.Parent.FullName "$name.zip"
    $pending = Join-Path $bundle.Parent.FullName "$name.zip.tmp"
    & tar --format zip -cf $pending -C $bundle.Parent.FullName "$name/NamOps-Fish-Logger.exe" "$name/app.jar" "$name/runtime"
    if ($LASTEXITCODE -ne 0) { throw 'Windows ZIP creation failed.' }
    if (Test-Path -LiteralPath $zip) {
        [IO.File]::Replace($pending, $zip, [NullString]::Value)
    } else {
        [IO.File]::Move($pending, $zip)
    }
    Get-Item -LiteralPath $zip
} finally {
    Pop-Location
}
