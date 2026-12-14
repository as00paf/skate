# SCR-22: first Kotlin script compile in test JVMs

Status: done on `agents/scripting`. The test JVMs only benefit once `build.gradle.kts` sets the system property (see
"What is left").

## Where the time goes

QA-38 measured 20 to 30 s for the first `.kts` compile in a CI test fork (Windows shard runners, 2 to 3 forks per
runner, coverage on in the first measured run). Measured here (local Windows host, through the build queue), with a
script that uses the reified API and JOML:

| Measurement | First compile | 2nd | 3rd |
|---|---|---|---|
| Gradle test JVM, whole test classpath (104 entries) | 6.4 s | 0.45 s | 0.45 s |
| Gradle test JVM, classpath cut to engine classes + kotlin-stdlib + JOML | 6.1 s | 0.43 s | 0.46 s |
| Plain JVM, `-Xshare:off` (as the test task runs) | 3.8 to 5.0 s | 0.3 to 0.4 s | 0.3 to 0.4 s |
| Plain JVM, `-Xshare:auto` | 3.4 s | 0.28 s | 0.27 s |
| Plain JVM, `-XX:TieredStopAtLevel=1` (C1 only) | 2.5 s | 0.22 s | 0.21 s |
| Plain JVM, 2 CPUs (`-XX:ActiveProcessorCount=2`) | 3.1 s | 0.32 s | 0.27 s |
| Plain JVM, AppCDS archive of a compile run | 3.9 s | 0.36 s | 0.33 s |

The cost is the embedded Kotlin compiler warming up (class loading, JIT, environment setup), paid once per JVM.
Classpath size is not the cause, and CDS barely helps. C1-only JIT cuts it by about a third, but it would slow every
CPU-heavy test in the suite, so it is not proposed here. The 20 to 30 s on CI is this same warm-up on a slower,
shared runner.

## What changed

The way to skip the warm-up is not to run the compiler: load a jar compiled by an earlier JVM.

- `SharedScriptCache` (`engine/scripting/host`): a folder of compiled script jars shared by every JVM that points at
  it, keyed by SHA-256 of the source plus a fingerprint: the script API's class files, the Kotlin version, the JOML
  jar and the compile options (base class, default imports, `-jvm-target`). When the API changes, the cache misses
  instead of loading a jar built against the old API. Jars are written to a temporary file and moved into place, so
  parallel forks can share the folder. A jar that cannot be read counts as a miss and is compiled again.
- `KotlinScriptHost` takes `sharedCacheDir`, by default the `skate.scripts.compileCache` system property (unset means
  off, so the editor and exported games are unchanged). Lookup order: memory, project cache, shared cache, compiler.
  On a shared hit, the jar is also copied into the project cache, because export cooks from that folder; if the copy
  fails, the hit counts as a miss and the compiler runs. New counter: `sharedCacheHits`.
- Tests: `SharedScriptCacheTest` (fresh host loads another host's jar; shared hit fills the project cache; unreadable
  jar recompiles; key depends on the fingerprint; fingerprint computed from the API classes; no folder, no jars).

## Before / after (first compile in a JVM)

| | Before | After, shared cache cold | After, shared cache warm |
|---|---|---|---|
| Gradle test JVM (test class run alone) | 3.2 to 6.4 s | 3.2 s | **0.095 s** |
| Plain JVM, `-Xshare:off` | 4.1 to 5.0 s | 3.9 s | **0.14 to 0.17 s** |

Later compiles of cached sources drop from about 0.4 s to about 0.035 s. A source no JVM has compiled yet still pays
the warm-up (3 to 6 s locally). That is under 10 s here but not on CI runners, where only the first fork that compiles a
given source pays it.

## What is left (not in the scripting domain)

1. `build.gradle.kts`, `tasks.withType<Test>().configureEach`: add
   `systemProperty("skate.scripts.compileCache", layout.buildDirectory.dir("kts-cache").get().asFile.absolutePath)`.
   Locally the folder survives runs until `clean`, so reruns skip the compiler. On CI, forks of a shard share it.
2. Optional, CI: cache `build/kts-cache` with `actions/cache`, keyed on a hash of
   `src/main/kotlin/com/pafoid/skate/engine/scripting/api/**` and the Kotlin version, so shards start warm. Stale jars
   are harmless (the fingerprint misses), they only take disk space.
