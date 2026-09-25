param(
    [string]$Destination = (Join-Path $PSScriptRoot "RideBossScreenshots"),
    [string]$DeviceSerial = ""
)

$ErrorActionPreference = "Stop"

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$packageName = "com.aistudio.rideboss.rkpvw"
$remoteDir = "/sdcard/Android/data/$packageName/files/pc_screenshot_sync"

if (-not (Test-Path $adb)) {
    throw "ADB not found at $adb"
}

New-Item -ItemType Directory -Force -Path $Destination | Out-Null

function Invoke-Adb {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    if ($DeviceSerial) {
        & $adb -s $DeviceSerial @Args
    } else {
        & $adb @Args
    }
}

$state = (Invoke-Adb get-state 2>$null | Select-Object -First 1)
if ($state -ne "device") {
    throw "No authorized Android device is connected over ADB."
}

Write-Host "Ride Boss screenshot sync is running."
Write-Host "Phone: $remoteDir"
Write-Host "PC:    $Destination"
Write-Host "Press Ctrl+C to stop."

while ($true) {
    try {
        $files = Invoke-Adb shell "find '$remoteDir' -maxdepth 1 -type f -name '*.jpg' 2>/dev/null" |
            ForEach-Object { $_.Trim() } |
            Where-Object { $_ }

        foreach ($remoteFile in $files) {
            $name = [System.IO.Path]::GetFileName($remoteFile)
            if (-not $name) { continue }

            $localFile = Join-Path $Destination $name
            if (-not (Test-Path $localFile)) {
                $pullArgs = @("pull", $remoteFile, $localFile)
                $result = Invoke-Adb @pullArgs 2>&1
                if (Test-Path $localFile) {
                    Write-Host ("[{0}] Synced {1}" -f (Get-Date -Format "HH:mm:ss"), $name)
                    # Delete only the temporary PC-sync mirror. The original private History
                    # screenshot remains untouched inside Ride Boss internal storage.
                    Invoke-Adb shell "rm -f -- '$remoteFile'" | Out-Null
                } else {
                    Write-Warning ("Could not sync {0}: {1}" -f $name, ($result -join " "))
                }
            } else {
                # Local copy already exists, so the mirror can be safely cleared.
                Invoke-Adb shell "rm -f -- '$remoteFile'" | Out-Null
            }
        }
    } catch {
        Write-Warning $_.Exception.Message
    }

    Start-Sleep -Seconds 2
}
