#!/usr/bin/env bash
# Runs the in-game test suites on a real Minecraft 26.4 server.
timeout 900 ./gradlew runGameTest --stacktrace > ci-out/gametest.log 2>&1
echo "gametest exit: $?" >> ci-out/status.txt
report=$(find build -name '*.xml' -path '*junit*' -o -name 'junit.xml' 2>/dev/null | head -1)
[ -n "$report" ] && cp "$report" ci-out/junit.xml
exit 0
