#!/usr/bin/env python3
"""Write the ProGuard configuration of the QA-50 reachability pass to stdout.
Usage: python3 -I tools/scripts/cleanup_report_proguard_conf.py <repo-root> <gradle-files-2.1-dir> <jdk-jmods-dir> <out-dir>
Roots: every `main`, every ServiceLoader implementation (META-INF/services), GameModule implementations,
component fields (inspected by reflection) and kotlinx serializers. Library jars: one version per artifact of the
Gradle cache. Only -printusage matters; the output jar is a by-product."""
import os, sys

ROOT, GRADLE, JMODS, OUT = sys.argv[1:5]
best = {}
for d, _, fs in os.walk(GRADLE):
    for f in fs:
        if not f.endswith(".jar") or f.endswith(("-sources.jar", "-javadoc.jar")) or "natives" in f:
            continue
        j = os.path.join(d, f)
        parts = j.split("/files-2.1/")[1].split("/")
        if parts[0].startswith("com.pafoid"):
            continue
        key = (parts[0], parts[1], f.replace(parts[2], "V"))
        if key not in best or parts[2] > best[key][0]:
            best[key] = (parts[2], j)
for m in ("build/classes/kotlin/main", "engine-runtime/build/classes/kotlin/main",
          "engine-desktop/build/classes/kotlin/main", "tools/cli/build/classes/kotlin/main",
          "tools/mcp/build/classes/kotlin/main"):
    print(f"-injars '{ROOT}/{m}'")
print(f"-outjars '{OUT}/pg-out.jar'")
for m in sorted(os.listdir(JMODS)):
    print(f"-libraryjars '{JMODS}/{m}'(!**.jar;!module-info.class)")
for _, j in sorted(best.values(), key=lambda x: x[1]):
    print(f"-libraryjars '{j}'")
print(f"""-dontobfuscate
-dontoptimize
-dontpreverify
-ignorewarnings
-dontnote
-dontwarn **
-printusage '{OUT}/usage.txt'
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Kotlin*
-keepclasseswithmembers class * {{ public static void main(java.lang.String[]); }}
-keep class * implements com.pafoid.skate.engine.modules.GameModule {{ *; }}
-keepclassmembers class **$$serializer {{ *; }}
-keepclassmembers class * {{ *** Companion; }}
-keepclassmembers enum * {{ public static **[] values(); public static ** valueOf(java.lang.String); }}
-keepclassmembers class * extends com.pafoid.skate.engine.ecs.components.Component {{ <fields>; <init>(...); }}""")
for base in ("engine-runtime", "engine-desktop", "android", "src", "tools/cli", "tools/mcp"):
    sd = f"{ROOT}/{base}/src/main/resources/META-INF/services"
    if os.path.isdir(sd):
        for f in sorted(os.listdir(sd)):
            for line in open(os.path.join(sd, f)):
                line = line.split("#")[0].strip()
                if line:
                    print(f"-keep class {line} {{ <init>(...); }}")
