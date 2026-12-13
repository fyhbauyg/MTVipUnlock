#!/bin/bash
# 一键诊断
#   bash diagnose.sh [输出文件]        单次快照
#   bash diagnose.sh -r [输出文件]     快照 → 重启 MT → 再快照，并给出对比
ADB=/c/WINDOWS/platform-tools/adb.exe
S="su -c"
REPEAT=0
if [ "$1" = "-r" ]; then REPEAT=1; shift; fi
OUT="${1:-mtvip-diag.txt}"

snap(){
  echo "--- 时间 ---"; date '+%F %T'
  echo "--- 设备 ---"
  $ADB shell getprop ro.product.model | tr -d '\r'
  $ADB shell getprop ro.build.version.release | tr -d '\r'
  echo "--- 模块 ---"
  $ADB shell 'dumpsys package com.yg.mtvip | grep -m1 versionName' | tr -d '\r'
  echo "--- MT ---"
  $ADB shell 'dumpsys package bin.mt.plus | grep -m1 versionName' | tr -d '\r'
  echo "pid=$($ADB shell 'pidof bin.mt.plus' | tr -d '\r')"
  $ADB shell 'dumpsys window | grep -m1 mCurrentFocus' | tr -d '\r'
  echo "--- 门类/自证 ---"
  $ADB shell "$S 'grep -E \"gate scan level|gate ranked|gate candidate|gate class|VIP hooks|selfcheck\" /sdcard/MT2/mtvip.log 2>/dev/null | tail -8'" | tr -d '\r'
  echo "--- 崩溃计数 ---"
  $ADB shell "$S 'logcat -d -b crash 2>/dev/null | grep -c FATAL'" | tr -d '\r'
  echo "--- 配置 ---"
  $ADB shell "$S 'cat /sdcard/MT2/mtvip.conf 2>/dev/null'" | tr -d '\r'
}

key(){
  # 从快照里抽出可以对比的关键值
  grep -oE 'gate class = [^ ]+|VIP hooks installed: [0-9]+|selfcheck: Z=[0-9]+ J=[0-9]+ S=[0-9]+ total=[0-9]+|pid=[0-9]+|versionName=[0-9.]+' "$1" | tr '\n' ' '
}

if [ "$REPEAT" -eq 0 ]; then
  { echo "==== MTVip 诊断 $(date '+%F %T') ===="; snap; } > "$OUT" 2>&1
  echo "saved -> $OUT"
  exit 0
fi

A=/tmp/mtvip-diagA.$$
{ echo '==== A: 当前状态 ===='; snap; } > "$A" 2>&1
echo "A 抓取完成，重启 MT…"
$ADB shell "$S 'am force-stop bin.mt.plus'" >/dev/null 2>&1
sleep 2
$ADB shell 'am start -n bin.mt.plus/.MainLightIcon' >/dev/null 2>&1
sleep 40
B=/tmp/mtvip-diagB.$$
{ echo '==== B: 重启后 ===='; snap; } > "$B" 2>&1

{ cat "$A"; echo; cat "$B"; echo; echo '==== 对比 ===='
  echo "A: $(key "$A")"
  echo "B: $(key "$B")"
} > "$OUT" 2>&1
rm -f "$A" "$B"
echo "saved -> $OUT"
grep -A3 '==== 对比 ====' "$OUT"