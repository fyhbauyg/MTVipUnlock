#!/bin/bash
set -e
cd /c/Users/congge/Documents/dsh/mtvip/module
bash build.sh 2>&1 | tail -2
ADB=/c/WINDOWS/platform-tools/adb.exe
$ADB push MTVipUnlock-v1.0.apk /data/local/tmp/mod.apk >/dev/null 2>&1
$ADB shell "su -c 'pm install -r -d /data/local/tmp/mod.apk'" | tail -1
$ADB shell 'dumpsys package com.yg.mtvip | grep -m1 versionName' | tr -d '\r'
cd /c/Users/congge/Documents/dsh
VER="${1:-$(grep -o 'android:versionName="[^"]*"' mtvip/module/AndroidManifest.xml | head -1 | cut -d'"' -f2)}"
python tools/pack_mtvip.py "$VER"