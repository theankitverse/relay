#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/checks
javac -encoding UTF-8 -cp 'libs/*' -d build/checks checks/*.java src/main/java/in/relay/scan/{Qr,Payment,MenuFlow,Rehearsal}.java
java -cp 'build/checks:libs/*' in.relay.scan.Check
java -cp 'build/checks:libs/*' in.relay.scan.AssistCheck
