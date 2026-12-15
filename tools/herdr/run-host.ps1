# Windows side of skate-builder's run lane (TLG-89): finds the app window, times the session, closes it.
#   run-host.ps1 list                         visible GLFW windows as JSON [{hwnd, pid, title}]
#   run-host.ps1 session <hwnd> <seconds>    waits <seconds> (or until the window goes away), closes the window
#       (WM_CLOSE, then Stop-Process after 15 s) and prints a JSON summary. The app writes its own screenshots and
#       video frames (REN-103, SKATE_RUN_CAPTURE_*): a grab from outside (PrintWindow, the screen) is black for a GL
#       window on this host (TLG-96).
#   run-host.ps1 kill <pid>                   stops the app process (a cancelled or timed-out job)
param([string]$Verb, [string]$A1 = "", [string]$A2 = "")
$ErrorActionPreference = "Stop"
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
    [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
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
    "session" {
        $h = [IntPtr][int64]$A1; $seconds = [double]$A2
        $appPid = [SkateWin]::Pid($h)
        $title = [SkateWin]::Title($h)
        $gone = $null
        $clock = [Diagnostics.Stopwatch]::StartNew()
        while ($clock.Elapsed.TotalSeconds -lt $seconds) {
            if (-not [SkateWin]::IsWindow($h)) { $gone = [math]::Round($clock.Elapsed.TotalSeconds, 1); break }
            Start-Sleep -Milliseconds 100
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
            pid = [int]$appPid; title = $title; seconds = [math]::Round($clock.Elapsed.TotalSeconds, 1)
            gone_at = $gone; closed = $closed
        }
    }
    default { Write-Error "unknown verb '$Verb'"; exit 2 }
}
