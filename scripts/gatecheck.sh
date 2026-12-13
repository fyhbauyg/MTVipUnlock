#!/bin/bash
ADB=/c/WINDOWS/platform-tools/adb.exe
$ADB shell "su -c 'grep -E \"gate scan level|gate ranked|gate candidate|gate class|VIP hooks\" /sdcard/MT2/mtvip.log'" | tr -d '\r'
