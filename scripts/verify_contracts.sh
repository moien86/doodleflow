#!/usr/bin/env bash
# Offline contract verification for the pure-contract modules (:core:model, :core:common, :core:domain).
#
# This is NOT a substitute for `./gradlew assembleDebug`. It type-checks and runs the unit tests of the
# three contract modules with the compiler and coroutines versions the project pins, using a framework
# jar in place of android.jar, so contracts can be validated where Google's Maven mirror is unreachable.
# It cannot see :app, the Compose modules, Hilt/KSP generation, Room or OpenCV.
#
# Usage (Git Bash on Windows, MSYS-style paths are converted for -cp):
#   KOTLINC_HOME=/c/path/to/kotlinc \
#   COROUTINES_JAR=/c/path/kotlinx-coroutines-core-jvm-1.9.0.jar \
#   FRAMEWORK_JAR=/c/path/android-all.jar \
#   JUNIT_JAR=/c/path/junit-4.13.2.jar HAMCREST_JAR=/c/path/hamcrest-core-1.3.jar \
#   RUN_TESTS=1 bash scripts/verify_contracts.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
for var in KOTLINC_HOME COROUTINES_JAR FRAMEWORK_JAR JUNIT_JAR HAMCREST_JAR; do
  [ -n "${!var:-}" ] || { echo "set $var first (see the usage block)"; exit 2; }
done
KOTLINC="$KOTLINC_HOME/bin/kotlinc"

# kotlinc on Windows wants Windows-style, semicolon-separated classpath entries.
w() { cygpath -w "$1" 2>/dev/null || echo "$1"; }
MAIN_CP="$(w "$COROUTINES_JAR");$(w "$FRAMEWORK_JAR");$(w "$JUNIT_JAR");$(w "$HAMCREST_JAR")"
KOTLINC_LIB="$(w "$KOTLINC_HOME/lib")"

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
MAIN_OUT="$(w "$OUT/main")"
TEST_OUT="$(w "$OUT/test")"

mapfile -t MAIN_SRC < <(find "$ROOT/core/model/src/main/kotlin" "$ROOT/core/common/src/main/kotlin" \
  "$ROOT/core/domain/src/main/kotlin" -name '*.kt' | sort)
mapfile -t TEST_SRC < <(find "$ROOT/core/model/src/test/kotlin" "$ROOT/core/domain/src/test/kotlin" \
  -name '*.kt' 2>/dev/null | sort)

echo "== compiling ${#MAIN_SRC[@]} contract sources =="
"$KOTLINC" -nowarn -jvm-target 17 -cp "$MAIN_CP" "${MAIN_SRC[@]}" -d "$MAIN_OUT"
echo "main: OK"

if [ ${#TEST_SRC[@]} -eq 0 ]; then
  echo "no test sources; stopping"
  exit 0
fi

echo "== compiling ${#TEST_SRC[@]} test sources =="
"$KOTLINC" -nowarn -jvm-target 17 -cp "$MAIN_CP;$MAIN_OUT;$KOTLINC_LIB/kotlin-test.jar;$KOTLINC_LIB/kotlin-test-junit.jar" \
  "${TEST_SRC[@]}" -d "$TEST_OUT"
echo "tests compiled: OK"

if [ -n "${RUN_TESTS:-}" ]; then
  [ -n "${JAVA_HOME:-}" ] || { echo "set JAVA_HOME (JDK 17+) to run the tests"; exit 2; }
  CLASSES=$(cd "$OUT/test" && find . -name '*Test.class' | sed 's|^\./||; s|\.class$||; s|/|.|g')
  [ -n "$CLASSES" ] || { echo "no test classes"; exit 1; }
  "$(w "$JAVA_HOME/bin/java")" -cp "$MAIN_CP;$MAIN_OUT;$TEST_OUT;$KOTLINC_LIB/kotlin-stdlib.jar;$KOTLINC_LIB/kotlin-test.jar;$KOTLINC_LIB/kotlin-test-junit.jar" \
    org.junit.runner.JUnitCore $CLASSES
fi
