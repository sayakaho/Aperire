#!/usr/bin/env sh
set -eu

# Auto-scale Gradle/Kotlin daemon heap, GC, and worker concurrency on CI runners.
# >= 12 GB (e.g. 16 GB public GitHub runners): 7g Gradle + 1g Metaspace, 4g Kotlin, full vCPU workers, ParallelGC.
# < 12 GB (e.g. 7 GB private GitHub runners): keep conservative repo gradle.properties heap/workers.

MEM_KB="$(awk '/^MemTotal:/ { print $2; exit }' /proc/meminfo 2>/dev/null || echo 0)"
MEM_MB="$((MEM_KB / 1024))"
CPU_CORES="$(nproc 2>/dev/null || getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)"
GRADLE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
PROPS_FILE="${GRADLE_HOME}/gradle.properties"

mkdir -p "$GRADLE_HOME"
if [ -f "$PROPS_FILE" ]; then
  TMP_FILE="${PROPS_FILE}.tmp.$$"
  grep -Ev '^(org\.gradle\.jvmargs|kotlin\.daemon\.jvmargs|org\.gradle\.workers\.max|org\.gradle\.parallel|org\.gradle\.vfs\.watch)=' "$PROPS_FILE" > "$TMP_FILE" || true
  mv "$TMP_FILE" "$PROPS_FILE"
fi

if [ "$MEM_MB" -ge 12288 ]; then
  {
    printf '%s\n' "org.gradle.jvmargs=-Xmx7168m -XX:MaxMetaspaceSize=1024m -XX:+UseParallelGC -XX:ParallelGCThreads=${CPU_CORES} -Dfile.encoding=UTF-8"
    printf '%s\n' "kotlin.daemon.jvmargs=-Xmx4096m -XX:+UseParallelGC -XX:ParallelGCThreads=${CPU_CORES}"
    printf '%s\n' "org.gradle.workers.max=${CPU_CORES}"
    printf '%s\n' 'org.gradle.parallel=true'
    printf '%s\n' 'org.gradle.vfs.watch=false'
  } >> "$PROPS_FILE"
  echo "CI Gradle tuned for ${MEM_MB} MB / ${CPU_CORES} vCPU host (Gradle 7g + Metaspace 1g, Kotlin 4g, workers=${CPU_CORES}, ParallelGC)."
else
  {
    printf '%s\n' 'org.gradle.vfs.watch=false'
  } >> "$PROPS_FILE"
  echo "Using default gradle.properties heap for ${MEM_MB} MB / ${CPU_CORES} vCPU host (Gradle 2g + Metaspace 512m, Kotlin 2.5g)."
fi
