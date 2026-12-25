#!/bin/bash
# Runs one shard of the instrumented tests on the one emulator of this machine, with the same filters and retries as
# .circleci/config.yml. Writes out/summary.txt. For the review only, drop it before a merge.
set -u
SHARD=$1; DEV=emulator-5554; PKG=info.nightscout.androidaps; RUNNER=$PKG.test/app.aaps.runners.AapsTestRunner
CAT=app.aaps.testcategories; S=out/summary.txt; mkdir -p out; : > $S
adb -s $DEV logcat -G 16M || true

if [ "$SHARD" = modules ]; then
  TASKS=""
  for m in $(find . -type d -name androidTest -not -path "*/build/*" -printf "%h\n" | sed 's|/src$||; s|^\./||; s|/|:|g'); do
    [ "$m" = app ] && continue
    grep -q "^include ':$m'" settings.gradle && TASKS="$TASKS :$m:connectedDebugAndroidTest"
  done
  for m in $(find . -type d -name androidDeviceTest -not -path "*/build/*" -printf "%h\n" | sed 's|/src$||; s|^\./||; s|/|:|g'); do
    grep -q "^include ':$m'" settings.gradle && TASKS="$TASKS :$m:connectedAndroidDeviceTest"
  done
  echo "tasks: $TASKS" | tee -a $S
  mkdir -p ~/.gradle; printf 'org.gradle.jvmargs=-Xmx3g -Xss4m\norg.gradle.workers.max=2\nkotlin.daemon.jvm.options=-Xmx3g\n' > ~/.gradle/gradle.properties
  bash .github/mock-devices/gradle.sh --continue $TASKS; RC=$?; tail -c 200000 build.log
  { echo "gradle exit: $RC"; python3 -I .github/mock-devices/summary.py; } >> $S
  exit $RC
fi

for a in app/build/outputs/apk/full/debug/app-full-debug.apk app/build/outputs/apk/androidTest/full/debug/app-full-debug-androidTest.apk; do
  for try in 1 2 3; do O=$(adb -s $DEV install -r -d "$a" 2>&1); echo "$a: $O"; case "$O" in *Success*) break ;; esac; sleep 15; done
done

case "$SHARD" in
  pumps-*)
    N=${SHARD#pumps-}; Q=/tmp/scenarios
    bash .circleci/scenario-worker.sh --make-list $DEV || { echo "no work list" >> $S; exit 1; }
    sed -n "${N}~4p" $Q/list > $Q/part; mv $Q/part $Q/list; wc -l < $Q/list | tr -d ' ' > $Q/count
    bash .circleci/scenario-worker.sh $DEV
    cat $Q/summary >> $S
    for f in $Q/out-*.txt; do echo "$(basename $f): $(grep -hE '^OK \(|^Tests run' $f | tail -1)" >> $S; grep -h -A12 "^Error in\|^[0-9]*) " $f | head -80 >> $S; done
    [ "$(ls $Q/rc | wc -l)" = "$(cat $Q/count)" ] && ! grep -L '^0$' $Q/rc/* | grep -q .
    exit $? ;;
  A|B) FILTER="-e annotation $CAT.Shard$SHARD" ;;
  # C crashed: its tests build the app several times in one process, and the wizard then opens a data store twice
  wizard) FILTER="-e class app.aaps.e2e.SetupWizardE2ETest" ;;
  C-rest) FILTER="-e notClass app.aaps.e2e.SetupWizardE2ETest -e notAnnotation $CAT.ShardA,$CAT.ShardB,$CAT.ShardD" ;;
  lost-write) FILTER="-e class app.aaps.e2e.DanaRScenarioTest#aLostProfileWriteIsNotDone,app.aaps.e2e.DanaRv2ScenarioTest#aLostProfileWriteIsNotDone" ;;
  C) FILTER="-e notAnnotation $CAT.ShardA,$CAT.ShardB,$CAT.ShardD" ;;
esac
RC=1
for attempt in 1 2 3; do
  adb -s $DEV logcat -c || true
  OUT=shard-$SHARD-$attempt.txt
  adb -s $DEV shell am instrument -w -r $FILTER $RUNNER > $OUT 2>&1
  tail -n 200 $OUT
  adb -s $DEV logcat -d -v time | grep -E "RetryRule: |E2E_|FATAL EXCEPTION" || true
  adb -s $DEV logcat -d -v time | grep -E "RetryRule: |E2E_" | cut -c1-2500 | head -30 >> $S || true
  adb -s $DEV logcat -d -v time | grep -A45 "FATAL EXCEPTION" | cut -c1-300 | head -100 >> $S || true
  adb -s $DEV exec-out screencap -p > out/last-screen-$attempt.png 2>/dev/null || true
  { echo "attempt $attempt: $(grep -hE '^OK \(|^Tests run|Process crashed|INSTRUMENTATION_FAILED' $OUT | tr '\n' ' ')"; grep -h -A12 "^[0-9]*) " $OUT | head -150; } >> $S
  grep -qE "Process crashed|INSTRUMENTATION_FAILED" $OUT && continue
  grep -qE "^OK \(" $OUT && RC=0
  break
done
exit $RC
