#!/bin/bash
# Runs Gradle with the given arguments, the log goes to build.log. Maven Central sometimes answers a shared runner with
# "429 Too Many Requests". Then it waits and runs Gradle again: finished tasks and files already loaded are kept.
# A failed test or a compile error is never tried again. For the review only, drop it before a merge.
for attempt in 1 2 3 4 5; do
  ./gradlew --console=plain --no-daemon "$@" > build.log 2>&1; RC=$?
  [ $RC = 0 ] && break
  grep -qE "Received status code (429|502|503)|Too Many Requests|Read timed out" build.log || break
  echo "attempt $attempt: a file could not be loaded, waiting $((attempt * 90)) s"
  cp build.log "build-$attempt.log"
  sleep $((attempt * 90))
done
exit $RC
