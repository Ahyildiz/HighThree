# Phone helper: install the APK, run the on-device self-test, pull logs, open Track.
# USB: plug the phone in (USB debugging on) and run e.g.  .\tools\phone.ps1 autotest   (no -Ip needed).
# Wireless debugging (same LAN, or a VPN such as Tailscale):
#   pair once yourself:  adb pair <phone-ip>:<pair-port>   (type the code shown on the phone)
#   then:  .\tools\phone.ps1 connect -Ip <phone-ip> -Port <port shown under "IP address & Port">
# Actions: connect | status | install | autotest | pull | track. An already-connected device (USB or wireless) wins.
# On the LAN, adb mDNS can find the phone by itself; otherwise -Ip is required for the wireless case.
param([ValidateSet('connect','status','install','autotest','pull','track')][string]$Action = 'status',
      [string]$Ip = '', [int]$Port = 0)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$pkg = 'edu.itu.softsensors.highthree'
$ext = "/sdcard/Android/data/$pkg/files"
$portFile = Join-Path $PSScriptRoot '.phone_port'

function Get-Serial {
    # an already-connected device wins (USB or wireless)
    $devs = adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split "`t")[0] }
    if ($devs) { return @($devs)[0] }
    $p = if ($Port) { $Port } elseif (Test-Path $portFile) { [int](Get-Content $portFile) } else { 0 }
    if (-not $p) {
        # LAN only: mDNS advertises the connect port
        $m = adb mdns services | Select-String '_adb-tls-connect' | Select-Object -First 1
        if ($m -and $m.Line -match '(\d+\.\d+\.\d+\.\d+):(\d+)') { $Ip = $Matches[1]; $p = [int]$Matches[2] }
    }
    if (-not $p) { throw "No device on USB and no wireless port known. Plug in USB, or run: .\tools\phone.ps1 connect -Ip <phone-ip> -Port <port from Wireless debugging>" }
    if (-not $Ip) { throw "Wireless debugging needs the phone's IP: .\tools\phone.ps1 $Action -Ip <phone-ip> -Port $p" }
    $r = adb connect "${Ip}:$p" 2>&1 | Out-String
    if ($r -notmatch 'connected') { throw "adb connect ${Ip}:$p failed: $($r.Trim()). Is Wireless debugging on and the phone reachable (same LAN / VPN up)?" }
    Set-Content $portFile $p
    return "${Ip}:$p"
}
function Assert-NoCall($s) {
    $mode = adb -s $s shell dumpsys audio | Select-String 'Actual mode' | Select-Object -First 1 | Out-String
    if ($mode -notmatch 'MODE_NORMAL') { throw "Phone is in a call (audio mode not MODE_NORMAL); not touching the app." }
}

$s = Get-Serial
Write-Host "phone: $s"
switch ($Action) {
    'connect' { adb -s $s shell getprop ro.product.model }
    'status'  { adb -s $s shell getprop ro.product.model; adb -s $s shell dumpsys package $pkg | Select-String 'versionName|lastUpdateTime' }
    'install' {
        Assert-NoCall $s
        $apk = Join-Path $root 'HighThreeTracker.apk'
        if (-not (Test-Path $apk)) { $apk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk' }
        adb -s $s install -r -g $apk
        Start-Sleep 8
    }
    'autotest' {
        Assert-NoCall $s
        adb -s $s shell am force-stop $pkg
        adb -s $s shell rm -f "$ext/autotest.log"
        adb -s $s shell am start -n "$pkg/.MainActivity" --ez autotest true | Out-Null
        $t0 = Get-Date
        while (((Get-Date) - $t0).TotalSeconds -lt 120) {
            $log = adb -s $s shell cat "$ext/autotest.log" 2>$null | Out-String
            $sec = [int]((Get-Date) - $t0).TotalSeconds
            Write-Progress -Activity 'Autotest' -Status "$sec s / 120 s max" -PercentComplete ([Math]::Min(100, $sec * 100 / 60))
            if ($log -match 'AUTOTEST DONE') { break }
            Start-Sleep 3
        }
        Write-Progress -Activity 'Autotest' -Completed
        $log
    }
    'pull' {
        $dst = Join-Path $root ("docs\data\remote\" + (Get-Date -Format 'yyyyMMdd_HHmmss'))
        New-Item -ItemType Directory -Force $dst | Out-Null
        foreach ($f in 'live_joints.csv','autotest.log') { adb -s $s pull "$ext/$f" (Join-Path $dst $f) 2>$null }
        Get-ChildItem $dst | Select-Object Name, Length
    }
    'track' { Assert-NoCall $s; adb -s $s shell am start -n "$pkg/.MainActivity" --es screen track | Out-Null }
}
