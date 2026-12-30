#!/usr/bin/env bash
# 在已启动的模拟器上跑端到端测试，截图和日志放到 ./shots。CI 专用。
set -euo pipefail
adb install -g clash-meta.apk
adb install -g app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global window_animation_scale 0
# 模拟器自带的桌面偶尔卡死，系统弹窗会挡住被测界面
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb shell am instrument -w app.subprism.debug.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
mkdir -p shots
adb pull /sdcard/Android/data/app.subprism.debug/files/shots/. shots/ || true
adb logcat -d > shots/logcat.txt || true
grep -q '^OK (' result.txt
