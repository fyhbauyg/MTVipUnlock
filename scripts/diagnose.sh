#!/bin/bash
# 一键诊断：把排查要用的信息一次性抓出来，方便贴给助手
ADB=/c/WINDOWS/platform-tools/adb.exe
S="su -c"
OUT="${1:-mtvip-diag.txt}"
{
echo "==== MTVip 诊断 $(date '+%F %T') ===="
echo
echo '--- 设备 ---'
$ADB shell getprop ro.product.model | tr -d '\r'
$ADB shell getprop ro.build.version.release | tr -d '\r'
echo
echo '--- 模块 ---'
$ADB shell 'dumpsys package com.yg.mtvip | grep -m1 versionName' | tr -d '\r'
$ADB shell "$S 'ls -l /data/adb/modules/zygisk_lsposed/ 2>/dev/null | head -3'" | tr -d '\r'
echo
echo '--- MT ---'
$ADB shell 'dumpsys package bin.mt.plus | grep -m1 versionName' | tr -d '\r'
$ADB shell 'pidof bin.mt.plus' | tr -d '\r'
$ADB shell 'dumpsys window | grep -m1 mCurrentFocus' | tr -d '\r'
echo
echo '--- 门类/自证 ---'
$ADB shell "$S 'grep -E \"gate scan level|gate ranked|gate candidate|gate class|VIP hooks|selfcheck\" /sdcard/MT2/mtvip.log 2>/dev/null | tail -12'" | tr -d '\r'
echo
echo '--- 最近日志 ---'
$ADB shell "$S 'tail -12 /sdcard/MT2/mtvip.log 2>/dev/null'" | tr -d '\r'
echo
echo '--- 崩溃 ---'
$ADB shell "$S 'logcat -d -b crash 2>/dev/null | grep -c FATAL'" | tr -d '\r'
echo
echo '--- 配置 ---'
$ADB shell "$S 'cat /sdcard/MT2/mtvip.conf 2>/dev/null'" | tr -d '\r'
} > "$OUT" 2>&1
echo "saved -> $OUT"