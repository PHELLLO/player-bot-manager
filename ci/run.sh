#!/usr/bin/env bash
# Builds the mod and collects logs/outputs into ./ci-out for inspection.
mkdir -p ci-out
chmod +x gradlew
./gradlew build --stacktrace > ci-out/build.log 2>&1
status=$?
echo "build exit: $status" > ci-out/status.txt
cp build/libs/*.jar ci-out/ 2>/dev/null
if [ -s ci/probe.txt ]; then
  jar=$( { find ~/.gradle .gradle -name '*.jar' -path '*minecraft*' -size +15M; find ~/.gradle/caches/modules-2 -name '*.jar' -path '*fabric-api*' ! -name '*sources*'; } 2>/dev/null)
  echo "$jar" > ci-out/jars.txt
  cp_=$(echo "$jar" | paste -sd:)
  while read -r c; do
    [ -n "$c" ] && javap -classpath "$cp_" "$c"
  done < ci/probe.txt > ci-out/api.txt 2>&1
fi
[ -x ci/test.sh ] && [ $status = 0 ] && ci/test.sh
exit 0
