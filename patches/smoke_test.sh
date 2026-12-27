#!/usr/bin/env bash
# Smoke test del runtime experimental: arranca con un APK generico de F-Droid
# (software libre, sin relacion con NieR) en modo headless durante unos
# cuadros y confirma que el runtime realmente presento algo.
set -euo pipefail

apk=org.secuso.privacyfriendlysudoku_101.apk
curl -sSfL -o sudoku.apk "https://f-droid.org/repo/$apk" \
  || curl -sSfL -o sudoku.apk "https://f-droid.org/archive/$apk"

export WINAPK_HEADLESS=1
export WINAPK_HEADLESS_EXIT_AFTER_FRAMES=30

if ! timeout 600 ./Win.apk/bin/winapk-runtime.exe --apk sudoku.apk \
       --data "$(cygpath -w "$PWD/appdata")" > boot.log 2>&1; then
  tail -n 200 boot.log
  exit 1
fi

grep -E "frames presented" boot.log
