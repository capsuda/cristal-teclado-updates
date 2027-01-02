#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/test
javac --release 17 -encoding UTF-8 -d build/test \
  app/src/main/java/com/cristalteclado/android/{Predictions,Editing,SpanishWords}.java tests/KeyboardTest.java
java -cp build/test com.cristalteclado.android.KeyboardTest
