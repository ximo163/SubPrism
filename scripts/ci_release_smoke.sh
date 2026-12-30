#!/usr/bin/env bash
# 验证代码压缩后的 release 包：能启动，能读写状态，能解析订阅并生成配置。CI 专用（需要可 root 的模拟器）。
set -euo pipefail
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
"ruleSets":[{"policy":"DIRECT","path":"ACL4SSR/Clash/Telegram"}]}}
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
echo "release smoke OK"
