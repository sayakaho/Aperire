#!/usr/bin/env sh
set -eu

# Auto-scale Gradle/Kotlin daemon heap on CI runners based on host RAM.
# >= 12 GB (e.g. 16 GB public GitHub runners): 8g Gradle + 1g Metaspace + 3g Kotlin.
# < 12 GB (e.g. 7 GB private GitHub runners): fall back to repo gradle.properties (3.5g + 1.5g).

MEM_KB="$(awk '/^MemTotal:/ { print $2; exit }' /proc/meminfo 2>/dev/null || echo 0)"
MEM_MB="$((MEM_KB / 1024))"
GRADLE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
PROPS_FILE="${GRADLE_HOME}/gradle.properties"

mkdir -p "$GRADLE_HOME"
if [ -f "$PROPS_FILE" ]; then
  TMP_FILE="${PROPS_FILE}.tmp.$$"
  grep -Ev '^(org\.gradle\.jvmargs|kotlin\.daemon\.jvmargs)=' "$PROPS_FILE" > "$TMP_FILE" || true
  mv "$TMP_FILE" "$PROPS_FILE"
fi

if [ "$MEM_MB" -ge 12288 ]; then
  {
    printf '%s\n' 'org.gradle.jvmargs=-Xmx8192m -XX:MaxMetaspaceSize=1024m -XX:+UseG1GC -Dfile.encoding=UTF-8'
    printf '%s\n' 'kotlin.daemon.jvmargs=-Xmx3072m'
  } >> "$PROPS_FILE"
  echo "CI Gradle heap boosted for ${MEM_MB} MB host (Gradle 8g + Metaspace 1g, Kotlin 3g)."
else
  echo "Using default gradle.properties heap for ${MEM_MB} MB host (Gradle 3.5g + Metaspace 768m, Kotlin 1.5g)."
fi
