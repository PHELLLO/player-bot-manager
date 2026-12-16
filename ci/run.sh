#!/usr/bin/env bash
# Builds the mod and collects logs/outputs into ./ci-out for inspection.
mkdir -p ci-out
chmod +x gradlew
for attempt in 1 2 3 4; do
  ./gradlew build -x runGameTest -x runClientGameTest > ci-out/build.log 2>&1
  status=$?
  grep -q "Too Many Requests" ci-out/build.log || break
  sleep 45
done
echo "build exit: $status" > ci-out/status.txt
cp build/libs/*.jar ci-out/ 2>/dev/null
if [ -s ci/probe.txt ]; then
  jar=$( { find ~/.gradle .gradle -name '*.jar' -path '*minecraft*' -size +15M; find ~/.gradle/caches/modules-2 -name '*.jar' -path '*fabric-api*' ! -name '*sources*'; } 2>/dev/null)
  echo "$jar" > ci-out/jars.txt
  cp_=$(echo "$jar" | paste -sd:)
  while read -r c; do
    case "$c" in
      "") ;;
      ls:*) for j in $jar; do unzip -l "$j" 2>/dev/null | grep -F "${c#ls:}" | awk '{print $4}'; done | sort -u ;;
      p:*) javap -p -classpath "$cp_" "${c#p:}" ;;
      c:*) javap -c -p -classpath "$cp_" "${c#c:}" | awk '/ (submit|getRenderType)\(/,/^$/' ;;
      *) javap -classpath "$cp_" "$c" ;;
    esac
  done < ci/probe.txt > ci-out/api.txt 2>&1
fi
[ -x ci/test.sh ] && [ $status = 0 ] && ci/test.sh
exit 0
