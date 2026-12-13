#!/bin/bash
# 从干净工程树构建产物部署到设备并验收
set -e
ADB=/c/WINDOWS/platform-tools/adb.exe
SELF="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SELF/.." && pwd)"
APK="$ROOT/module/MTVipUnlock-v1.0.apk"
L=/data/adb/modules/zygisk_lsposed/lspctl

[ -f "$APK" ] || { echo "先跑 bash module/build.sh"; exit 1; }
$ADB push "$APK" /data/local/tmp/mod.apk >/dev/null 2>&1
$ADB shell "su -c 'pm install -r -d /data/local/tmp/mod.apk'" | tail -1
$ADB shell "su -c 'sh $L module enable com.yg.mtvip --user 0'" | tail -1
$ADB shell "su -c 'sh $L scope add com.yg.mtvip bin.mt.plus --user 0'" | tail -1
$ADB shell "su -c reboot" >/dev/null 2>&1
sleep 10
$ADB wait-for-device
for i in $(seq 1 70); do b=$($ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r'); [ "$b" = "1" ] && break; sleep 3; done
echo "boot=$b"
sleep 18
bash "$ROOT/scripts/verify_all.sh"
