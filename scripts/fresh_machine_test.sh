#!/bin/bash
ADB=/c/WINDOWS/platform-tools/adb.exe
S="su -c"
echo "== pm clear bin.mt.plus =="
$ADB shell "su -c 'pm clear bin.mt.plus'" | tail -1
sleep 2
$ADB shell "$S 'am force-stop bin.mt.plus'"; sleep 1
$ADB shell "monkey -p bin.mt.plus -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"; sleep 15
echo "== 首次界面 =="
$ADB shell "uiautomator dump /data/local/tmp/z.xml >/dev/null 2>&1; cat /data/local/tmp/z.xml" > /c/Users/congge/Documents/dsh/z.xml 2>/dev/null
tr '<' '\n' < /c/Users/congge/Documents/dsh/z.xml | grep -o 'text="[^"]\{1,\}"' | sed 's/text="//;s/"$//' | head -8 | tr '\n' '|'; echo
