#!/usr/bin/env bash
# 验证代码压缩后的 release 包：能启动，能读写状态，能解析订阅并生成配置。CI 专用（需要可 root 的模拟器）。
set -euo pipefail
mkdir -p shots
PKG=app.subprism
FILES=/data/data/$PKG/files
adb install -g app/build/outputs/apk/release/app-release.apk
adb root && adb wait-for-device
adb shell am start -W -n $PKG/.MainActivity
sleep 4
adb shell am force-stop $PKG

# 放入一份订阅缓存；地址故意不可用，走“拉取失败用缓存”的路径
cat > state.json <<'J'
{"subscriptions":[{"id":"s1","token":"smoke","name":"Smoke","url":"http://127.0.0.1:1/","fetchedAt":1}],
"rules":{"templateId":"ACL4SSR_Online","customRules":[{"id":"1","type":"DOMAIN","value":"smoke.example.com"}],
"ruleSets":[{"policy":"DIRECT","path":"ACL4SSR/Clash/Telegram"},{"policy":"REJECT","path":"ACL4SSR/Clash/BanEasyList"},
{"policy":"REJECT","path":"ACL4SSR/Clash/BanEasyListChina"},{"policy":"REJECT","path":"ACL4SSR/Clash/BanEasyPrivacy"}]}}
J
cat > s1 <<'Y'
proxies:
  - {name: 🇭🇰 香港 01, type: ss, server: hk.example.com, port: 443, cipher: aes-128-gcm, password: 0123}
Y
adb push state.json s1 /data/local/tmp/
adb shell "mkdir -p $FILES/sources && cp /data/local/tmp/state.json $FILES/ && cp /data/local/tmp/s1 $FILES/sources/ \
  && chown -R \$(stat -c %u:%g /data/data/$PKG) $FILES && restorecon -R $FILES"

adb shell content read --uri content://$PKG.config/smoke > smoke.yaml
head -30 smoke.yaml
grep -qF "DOMAIN,smoke.example.com,🚀 节点选择" smoke.yaml
grep -qF "DOMAIN-SUFFIX,t.me,DIRECT" smoke.yaml
grep -qF "password: 0123" smoke.yaml

adb shell am start -W -n $PKG/.MainActivity
sleep 4
adb exec-out screencap -p > shots/90-release.png
adb shell pidof $PKG
adb shell cat $FILES/state.json | grep -q '"servedAt"'

# 录一段标签切换和回弹，供人工查看动效
adb shell screenrecord --time-limit 15 --bit-rate 6000000 /sdcard/motion.mp4 &
sleep 2
adb shell input swipe 900 1200 250 1200 700; sleep 1
adb shell input swipe 900 1200 250 1200 250; sleep 1
adb shell input swipe 900 1200 300 1200 500; sleep 1
adb shell input tap 180 2230; sleep 1
adb shell input swipe 540 700 540 1500 600; sleep 1
wait
adb pull /sdcard/motion.mp4 shots/motion.mp4

# 应用列表：按界面文字点进去，确认能看到已安装的应用
tap() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb exec-out cat /sdcard/ui.xml > ui.xml; adb shell input tap $(python3 scripts/find_text.py ui.xml "$1"); sleep 3; }
tap 分流

# 三万多条规则时打开预览，记录界面线程有没有卡住（系统在一次卡顿超过 30 帧时才会写日志）
adb logcat -c
tap 按生效顺序查看
adb exec-out screencap -p > shots/92-release-preview.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb exec-out cat /sdcard/ui.xml | grep -oE '共 [0-9]+ 条' | head -1
# 先划一下让快速滚动条出现，再按住滑块慢慢往下拖，途中截图
adb shell "input swipe 540 1500 540 1200 100; input swipe 1062 665 1062 1700 4000" &
sleep 3
adb exec-out screencap -p > shots/93-release-fast-scroll.png
wait
echo "preview skipped frames: $(adb logcat -d --pid=$(adb shell pidof $PKG) | grep -oE 'Skipped [0-9]+ frames' | tr '\n' ' ')"
adb shell input keyevent 4
sleep 2

tap 指定应用走代理
tap 添加
sleep 3
adb exec-out screencap -p > shots/91-release-apps.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb exec-out cat /sdcard/ui.xml > ui.xml
grep -q com.github.metacubex.clash.meta ui.xml
echo "release smoke OK"
