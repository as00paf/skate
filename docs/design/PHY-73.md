# PHY-73: Jolt native blocked by Windows Smart App Control

## Result

Jolt loads on the dev PC with Smart App Control (SAC) **On**: jolt-jni is bumped from 6.2.0 to **8.0.0**
(`gradle/libs.versions.toml`). No code change. SAC judges an unsigned DLL by the cloud reputation of its hash, and the
6.2.0 `ReleaseSp` Windows binary we shipped has none. The 8.0.0 `ReleaseSp` binary passes.

## Setup (all probes read-only, SAC untouched)

- SAC state: `Get-MpComputerStatus).SmartAppControlState` = `On`;
  `HKLM\SYSTEM\CurrentControlSet\Control\CI\Policy\VerifiedAndReputablePolicyState` = 1.
- `Get-AuthenticodeSignature`: every jolt-jni **and** Libbulletjme Windows DLL is `NotSigned` (20 DLLs checked:
  jolt-jni 5.2.0 to 8.0.0 in ReleaseSp/ReleaseDp/DebugSp, Libbulletjme 22.0.3 SpRelease/DpRelease). Bullet is not
  trusted because of a signature.
- Load probe: a one-file `Probe.java` run by `java.exe` (JDK 17.0.20 Microsoft build) calling `System.load(path)`
  on each DLL in its own JVM. No Gradle.

## CodeIntegrity events before

`Microsoft-Windows-CodeIntegrity/Operational` (the log rolls over and only went back to 15:30 that day): 66 × event
3077 + 66 × 3033, all on `…\AppData\Local\Temp\skate-native-load*\natives\joltjni-96e9fe52d9958595\joltjni.dll`
(ConcurrentNativeLoadTest's fresh copies), none on bulletjme. Event data: `PolicyName=VerifiedAndReputableDesktop`
(the SAC policy, `{0283ac0f-fff1-49ae-ada1-8a933130cad6}`), `Requested Signing Level=2`, `Validated Signing Level=1`
(unsigned), `Status=0xc0e90002`, SHA256 flat hash `96E9FE52…FC8D` (jolt-jni 6.2.0 ReleaseSp).

## What was tried

| Probe | Result |
|---|---|
| Existing `%APPDATA%\Skate\natives\joltjni-96e9…\joltjni.dll` (extracted 2026-11-10) | **loads** |
| Same bytes, fresh copy in `%TEMP%` | refused ("An Application Control policy has blocked this file") |
| Same bytes, fresh copy in `%APPDATA%\Skate\natives\probe\` (user dir, same tree as the trusted file) | refused |
| Older top-level `%APPDATA%\Skate\natives\joltjni.dll` (same hash) | refused |
| Fresh `bulletjme.dll` 22.0.3 SpRelease / DpRelease in `%TEMP%` | load |
| Fresh jolt-jni 6.2.0 **ReleaseSp** | **refused** (stable, 3 fresh copies) |
| Fresh jolt-jni 5.2.0 ReleaseSp (never used on this PC) | refused (stable) |
| Fresh jolt-jni 6.2.0 ReleaseDp / DebugSp | load |
| Fresh jolt-jni 6.0.0, 6.1.1, 7.0.0, 8.0.0 (ReleaseSp, ReleaseDp, DebugSp) | all load (stable, 2 fresh rounds 20 s apart) |
| 5.2.0 ReleaseDp / DebugSp | load |

`fsutil file queryEA` shows why one 6.2.0 copy is trusted: each file carries a `$KERNEL.PURGE.ESBCACHE` extended
attribute with the cached CI verdict. The trusted Jolt copy has the same verdict bytes as the Bullet DLL; the refused
top-level copy has different ones. The verdict is cached **per file**, and a new file (any new extraction) is judged
again from the hash's reputation.

## Conclusions

1. **Extraction criterion and location do not matter.** The JSnapLoader route from the jolt-jni docs
   (`LoadingCriterion.CLEAN_EXTRACTION`, `DirectoryPath.USER_DIR`) only changes where and how often the file is
   written. A fresh copy under the user dir is refused like one in `%TEMP%`, and a clean extraction every start would make it
   worse: each new file is judged again and loses the cached allow. Our `NativeExtractor` already reuses an
   identical content-hashed copy, which is the best a loader can do.
2. **The verdict follows the hash's cloud reputation** (Intelligent Security Graph), not the signature or the
   path: a hash never seen on this PC (5.2.0 ReleaseSp) is refused, and most other unsigned jolt-jni builds pass.
   Bullet is not blocked because its binary has reputation, not because it is built differently.
3. **No other way to load it that SAC accepts** short of a trusted signature: `System.load` and JSnapLoader both
   go through `LoadLibrary`, and CodeIntegrity checks every image mapping. Copying the one trusted file (or a
   hard link to it, which shares the EA) would work only on this PC and is not a fix.

## Fix

jolt-jni 6.2.0 → 8.0.0 (released 2026-11-21, 26 days old: within the two-week rule). The API breaks in 7.0.0
(`MiscUtil.estimateCollisionResponse`, `ObjectVsBroadPhaseLayerFilter` made concrete) and 8.0.0 (`MotionProperties`
copy/`set()`, `PhysicsMaterialList` elements) touch nothing the backend uses. Jar layout
(`windows/x86-64/com/github/stephengold/joltjni.dll`) is unchanged; 8.0.0 has `ReleaseSp` jars for Windows64,
Linux64, Linux_ARM64, MacOSX64, MacOSX_ARM64 and the `jolt-jni-Android` `SpRelease` aar, so the export and Android
builds follow the version catalog unchanged.

## CodeIntegrity events after

`build.sh test --tests "…physics3d.native.*" --tests "…physics3d.jolt.*"`: 105 tests passed, no "load refused"
warning in the log. It extracted `%APPDATA%\Skate\natives\joltjni-5eaf295f3504cc2e\` (8.0.0) and
ConcurrentNativeLoadTest's fresh `%TEMP%` copies. CodeIntegrity 3077/3033 over that window: only the deliberate
6.2.0/5.2.0 probe copies (and an unrelated `CrashBang.exe`). No Jolt block from the test run.
`--tests "…physics3d.*"`: 596 passed, 1 skipped.

## Residual risk and recommendation

Reputation is a cloud verdict Microsoft can change, and each future jolt-jni bump may land on a hash without
reputation (as 6.2.0 ReleaseSp did). So:

- On every jolt-jni bump, run the load probe (or ConcurrentNativeLoadTest, which always makes fresh copies) on a
  SAC-on Windows machine before merging; pick a build whose fresh copy loads.
- `NativeLibraryLoader` already falls back to Bullet when Jolt is refused, so a refused hash degrades instead of
  crashing.
- For **exported games on players' PCs** the robust fix is a trusted Authenticode signature on the shipped
  `joltjni.dll` (and `bulletjme.dll`), e.g. Azure Trusted Signing in the export pipeline. That is a release and
  tooling decision, not a physics one; not needed to unblock development.
- Dropping Jolt is not warranted: the block was specific to one binary.
