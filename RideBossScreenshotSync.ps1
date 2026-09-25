param(
    [string]$Destination = (Join-Path $PSScriptRoot "RideBossScreenshots"),
    [string]$DeviceSerial = ""
)

$ErrorActionPreference = "Stop"

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$packageName = "com.aistudio.rideboss.rkpvw"
$remoteDir = "/sdcard/Android/data/$packageName/files/order_screenshots"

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
                } else {
                    Write-Warning ("Could not sync {0}: {1}" -f $name, ($result -join " "))
                }
            }
        }
    } catch {
        Write-Warning $_.Exception.Message
    }

    Start-Sleep -Seconds 2
}
