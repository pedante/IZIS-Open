#!/usr/bin/env bash
set -euo pipefail
: "${KOTLIN_LIB:?Point to a Kotlin 2.3.21 compiler lib directory}"
: "${JSON_JAR:?Point to org.json:json:20240303}"
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
source=smart-go/app/src/main/java/cn/izis/izisbridge/StudyAnalysis.kt
# Compile the production class unchanged with a fake clock, queue and socket boundary.
if [[ ${1:-} == --working-tree ]]; then
  cat "$repo/$source"
else
  git -C "$repo" show "${1:-f45c778}:$source"
fi |
  awk '/^internal data class StudyCandidate/{omit=1} /^internal class StudyAnalysis\(/{omit=0} !omit' > "$work/StudyAnalysis.kt"
runtime="$KOTLIN_LIB/kotlin-stdlib-2.3.21.jar:$JSON_JAR"
java -Xmx512m -cp "$KOTLIN_LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -classpath "$runtime" -d "$work/out" "$here/Clock.kt" "$here/StudyAnalysisRegression.kt" "$work/StudyAnalysis.kt"
java -cp "$work/out:$runtime" cn.izis.izisbridge.StudyAnalysisRegressionKt
