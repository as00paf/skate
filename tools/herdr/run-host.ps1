# Windows side of skate-builder's run lane (TLG-89): finds the app window, captures it, closes it.
#   run-host.ps1 list                         visible GLFW windows as JSON [{hwnd, pid, title}]
#   run-host.ps1 capture <hwnd> <seconds> <shots> <fps> <out dir>
#       shots: comma-separated seconds ("" = none); fps 0 = no video frames. Writes shot-<t>s.png and
#       frames\NNNNN.jpg into <out dir>, then closes the window (WM_CLOSE, then Stop-Process after 15 s) and prints a
#       JSON summary.
#   run-host.ps1 kill <pid>                   stops the app process (a cancelled or timed-out job)
param([string]$Verb, [string]$A1 = "", [string]$A2 = "", [string]$A3 = "", [string]$A4 = "", [string]$A5 = "")
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing
Add-Type @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;
public static class SkateWin {
    public delegate bool EnumProc(IntPtr h, IntPtr p);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr p);
    [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetClassName(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr dc, uint flags);
    [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    public static List<IntPtr> Glfw() {
        var found = new List<IntPtr>();
        EnumWindows((h, p) => {
            var c = new StringBuilder(64);
            GetClassName(h, c, 64);
            if (c.ToString() == "GLFW30" && IsWindowVisible(h)) found.Add(h);
            return true;
        }, IntPtr.Zero);
        return found;
    }
    public static string Title(IntPtr h) { var s = new StringBuilder(256); GetWindowText(h, s, 256); return s.ToString(); }
    public static uint Pid(IntPtr h) { uint pid; GetWindowThreadProcessId(h, out pid); return pid; }
}
"@

function Grab([IntPtr]$h) {
    $r = New-Object SkateWin+RECT
    if (-not [SkateWin]::GetWindowRect($h, [ref]$r)) { return $null }
    $w = $r.Right - $r.Left; $hh = $r.Bottom - $r.Top
    if ($w -le 0 -or $hh -le 0) { return $null }
    $bmp = New-Object System.Drawing.Bitmap $w, $hh
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $dc = $g.GetHdc()
    # PW_RENDERFULLCONTENT (2): DWM's copy of the window, which includes OpenGL content even when it is covered.
    $ok = [SkateWin]::PrintWindow($h, $dc, 2)
    $g.ReleaseHdc($dc)
    if (-not $ok) { $g.CopyFromScreen($r.Left, $r.Top, 0, 0, $bmp.Size) }
    $g.Dispose()
    return $bmp
}

switch ($Verb) {
    "list" {
        $out = @(foreach ($h in [SkateWin]::Glfw()) {
            @{ hwnd = [int64]$h; pid = [int][SkateWin]::Pid($h); title = [SkateWin]::Title($h) }
        })
        ConvertTo-Json -Compress -InputObject $out
    }
    "kill" {
        Stop-Process -Id ([int]$A1) -Force -ErrorAction SilentlyContinue
    }
    "capture" {
        $h = [IntPtr][int64]$A1; $seconds = [double]$A2; $fps = [double]$A4; $out = $A5
        $shots = @()
        if ($A3) { $shots = @($A3.Split(",") | ForEach-Object { [double]$_ } | Sort-Object) }
        $appPid = [SkateWin]::Pid($h)
        $title = [SkateWin]::Title($h)
        $frameDir = Join-Path $out "frames"
        if ($fps -gt 0) { New-Item -ItemType Directory -Force -Path $frameDir | Out-Null }
        $jpeg = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq "image/jpeg" }
        $quality = New-Object System.Drawing.Imaging.EncoderParameters 1
        $quality.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter ([System.Drawing.Imaging.Encoder]::Quality, [int64]80)
        $taken = @(); $frames = @(); $gone = $null; $width = 0; $height = 0
        $next = 0; $nextFrame = 0.0
        $clock = [Diagnostics.Stopwatch]::StartNew()
        while ($true) {
            $t = $clock.Elapsed.TotalSeconds
            if (-not [SkateWin]::IsWindow($h)) { $gone = [math]::Round($t, 1); break }
            $end = $t -ge $seconds
            $wantShot = $next -lt $shots.Count -and ($shots[$next] -le $t -or $end)
            $wantFrame = $fps -gt 0 -and $t -ge $nextFrame -and -not $end
            if ($wantShot -or $wantFrame) {
                $bmp = Grab $h
                if ($bmp) {
                    $width = $bmp.Width; $height = $bmp.Height
                    while ($next -lt $shots.Count -and ($shots[$next] -le $t -or $end)) {
                        $name = "shot-{0}s.png" -f $shots[$next]
                        $bmp.Save((Join-Path $out $name), [System.Drawing.Imaging.ImageFormat]::Png)
                        $taken += @{ file = $name; at = [math]::Round($t, 2) }
                        $next++
                    }
                    if ($wantFrame) {
                        $name = "{0:D5}.jpg" -f $frames.Count
                        $bmp.Save((Join-Path $frameDir $name), $jpeg, $quality)
                        $frames += @{ file = "frames/$name"; ms = [int]($t * 1000); w = $bmp.Width; h = $bmp.Height }
                        $nextFrame += 1.0 / $fps
                        if ($nextFrame -lt $t) { $nextFrame = $t }  # a slow grab drops frames instead of bursting
                    }
                    $bmp.Dispose()
                }
            }
            if ($end) { break }
            Start-Sleep -Milliseconds 20
        }
        $closed = "gone"
        if ($null -eq $gone) {
            [SkateWin]::PostMessage($h, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero) | Out-Null  # WM_CLOSE
            $closed = "wm_close"
            $p = Get-Process -Id $appPid -ErrorAction SilentlyContinue
            if ($p -and -not $p.WaitForExit(15000)) {
                Stop-Process -Id $appPid -Force -ErrorAction SilentlyContinue
                $closed = "killed"
            }
        }
        ConvertTo-Json -Compress -Depth 4 -InputObject @{
            pid = [int]$appPid; title = $title; width = $width; height = $height; seconds = [math]::Round($clock.Elapsed.TotalSeconds, 1)
            gone_at = $gone; closed = $closed; shots = @($taken); frames = @($frames)
        }
    }
    default { Write-Error "unknown verb '$Verb'"; exit 2 }
}
