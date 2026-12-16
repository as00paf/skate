#!/usr/bin/env bash
# QA-50: reproduce docs/audit/cleanup-candidates.tsv and the CPD numbers of docs/audit/cleanup-report.md.
# Runs offline jars with java, never Gradle. Run from the repo root:
#   tools/herdr/build.sh compile && tools/herdr/build.sh compile --module tools:cli && tools/herdr/build.sh compile --module tools:mcp
#   tools/scripts/cleanup_report.sh <work-dir>
# Needs java 17+, python3, curl, unzip, rsync. GRADLE_FILES (Gradle's modules-2/files-2.1) and JMODS (a JDK 17 jmods
# folder) default to the Windows locations seen from WSL.
set -euo pipefail
W=$(realpath -m "${1:?usage: cleanup_report.sh <work-dir>}")
R=$(pwd)
T=$(cd "$(dirname "$0")" && pwd)
GRADLE_FILES=${GRADLE_FILES:-$(ls -d /mnt/c/Users/*/.gradle/caches/modules-2/files-2.1 | head -1)}
JMODS=${JMODS:-$(ls -d "/mnt/c/Program Files/Microsoft/"jdk-17*/jmods | head -1)}
mkdir -p "$W/tools" "$W/src"
cd "$W/tools"
[ -f detekt-cli.jar ] || curl -sSL -o detekt-cli.jar https://github.com/detekt/detekt/releases/download/v1.23.8/detekt-cli-1.23.8-all.jar
[ -d pmd-bin-7.9.0 ] || { curl -sSL -o pmd.zip "https://github.com/pmd/pmd/releases/download/pmd_releases%2F7.9.0/pmd-dist-7.9.0-bin.zip"; unzip -q pmd.zip; }
[ -d proguard-7.6.1 ] || { curl -sSL -o proguard.zip https://github.com/Guardsquare/proguard/releases/download/v7.6.1/proguard-7.6.1.zip; unzip -q proguard.zip; }
cd "$R"

# Kotlin sources copied to a Linux folder (detekt and CPD are much faster off /mnt/c).
rsync -a --prune-empty-dirs --exclude='build/' --include='*/' --include='*.kt' --exclude='*' \
  ./src ./engine-runtime ./engine-desktop ./tools ./android "$W/src/"
S="$W/src"
MAIN=(src/main/kotlin engine-runtime/src/main/kotlin engine-desktop/src/main/kotlin tools/cli/src/main/kotlin tools/mcp/src/main/kotlin android/src/main/kotlin)
TESTS=(src/test/kotlin tools/cli/src/test/kotlin tools/mcp/src/test/kotlin)

# 1. detekt (default rules plus the unused-code rules, no baseline): intra-file unused code.
IN=$(printf "$S/%s," "${MAIN[@]}" "${TESTS[@]}")
java -jar "$W/tools/detekt-cli.jar" --input "${IN%,}" --config "$T/cleanup_report_detekt.yml" --build-upon-default-config \
  --report txt:"$W/detekt.txt" --jvm-target 17 > "$W/detekt.log" 2>&1 || true

# 2. PMD CPD: duplicates in main code (50 tokens; 75 with identifiers and literals ignored) and in tests (60 tokens).
P="$W/tools/pmd-bin-7.9.0/bin/pmd"
DIRS=(); for d in "${MAIN[@]}"; do DIRS+=(--dir "$S/$d"); done
TDIRS=(); for d in "${TESTS[@]}"; do TDIRS+=(--dir "$S/$d"); done
"$P" cpd --language kotlin --minimum-tokens 50 "${DIRS[@]}" --format xml --no-fail-on-violation > "$W/cpd-main50.xml" 2>/dev/null
"$P" cpd --language kotlin --minimum-tokens 75 --ignore-identifiers --ignore-literals "${DIRS[@]}" --format xml --no-fail-on-violation > "$W/cpd-main-struct.xml" 2>/dev/null
"$P" cpd --language kotlin --minimum-tokens 60 "${TDIRS[@]}" --format xml --no-fail-on-violation > "$W/cpd-test60.xml" 2>/dev/null
for f in cpd-main50 cpd-main-struct cpd-test60; do echo "$f: $(python3 -I "$T/cleanup_report_cpd.py" "$W/$f.xml" "$S/" 0)"; done

# 3. Name-based cross-reference scan (main, tests, scripts, resources, META-INF/services).
python3 -I "$T/cleanup_report_names.py" "$R" "$W/dead.tsv"

# 4. ProGuard reachability from the entry points (compiled classes of the five JVM modules).
python3 -I "$T/cleanup_report_proguard_conf.py" "$R" "$GRADLE_FILES" "$JMODS" "$W" > "$W/pg.pro"
java -Xmx6g -jar "$W/tools/proguard-7.6.1/lib/proguard.jar" @"$W/pg.pro" > "$W/pg.log" 2>&1
python3 -I "$T/cleanup_report_proguard_usage.py" "$W/usage.txt" "$R" "$W/pg.tsv"

# 5. Merge, owners, confidence; per-owner sections of the report.
python3 -I "$T/cleanup_report_merge.py" "$R" "$W/dead.tsv" "$W/pg.tsv" "$W/detekt.txt" "$S/" "$W/cleanup-candidates.tsv"
python3 -I "$T/cleanup_report_sections.py" "$W/cleanup-candidates.tsv" "$W/cpd-main50.xml" "$S/" > "$W/sections.md"
echo "candidates: $W/cleanup-candidates.tsv; per-owner sections: $W/sections.md"
