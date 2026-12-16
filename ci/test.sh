#!/usr/bin/env bash
# Runs the in-game test suites on a real Minecraft 26.4 server.
timeout 900 ./gradlew runGameTest --stacktrace > ci-out/gametest.log 2>&1
echo "gametest exit: $?" >> ci-out/status.txt
report=$(find build -name '*.xml' -path '*junit*' -o -name 'junit.xml' 2>/dev/null | head -1)
[ -n "$report" ] && cp "$report" ci-out/junit.xml
if [ -f ci/client-tests ]; then
  (sudo apt-get update -qq; sudo apt-get install -y -qq xvfb mesa-vulkan-drivers libgl1-mesa-dri > /dev/null) > ci-out/apt.log 2>&1
  timeout 900 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClientGameTest --stacktrace > ci-out/clientgametest.log 2>&1
  echo "client gametest exit: $?" >> ci-out/status.txt
  find build -name '*.png' -path '*screenshots*' -exec cp {} ci-out/ \; 2>/dev/null
fi
exit 0
