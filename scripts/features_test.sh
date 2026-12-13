#!/bin/bash
# 功能级验收（在 verify_all.sh 之外补的界面/功能抽查）
#   1) 插件页：日志按钮 → 导出文件；CSV 表头含 category,frozen；分类分组标题；分类按钮
#   2) 列表页：排序/卸载/冻结 按钮可见
#   3) 设置面板：检查更新 按钮可见
ADB=/c/WINDOWS/platform-tools/adb.exe
S="su -c"
Z="${Z:-/c/Users/congge/Documents/dsh/z.xml}"
PKG=bin.mt.plus
# 会抢焦点的其它应用（带悬浮球的写作工具）先停掉，否则抓到的不是 MT 的界面
OTHER=com.congge.musewrite
PASS=0; FAIL=0
ok(){ echo "  [PASS] $1"; PASS=$((PASS+1)); }
bad(){ echo "  [FAIL] $1"; FAIL=$((FAIL+1)); }
d(){ $ADB shell "$S 'am force-stop $OTHER'" >/dev/null 2>&1; $ADB shell "uiautomator dump /data/local/tmp/z.xml >/dev/null 2>&1; cat /data/local/tmp/z.xml" > "$Z" 2>/dev/null; }
t(){ tr '<' '\n' < "$Z" | grep -o 'text="[^"]\{1,\}"' | sed 's/text="//;s/"$//'; }
bep(){ tr '<' '\n' < "$Z" | grep -F "text=\"$1\"" | tail -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' '; }
tap(){ [ -z "$1" ] && return 1; set -- $1; $ADB shell "$S 'input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 ))'" >/dev/null 2>&1; }
ensure_drawer(){
  for i in 1 2 3; do d; t | grep -q '^本地$' && return 0
    $ADB shell "$S 'input tap 75 145'" >/dev/null 2>&1; sleep 3
    d; t | grep -q '^本地$' && return 0
    $ADB shell "$S 'input tap 60 110'" >/dev/null 2>&1; sleep 3; done
  return 1
}

$ADB shell "$S 'am force-stop $PKG'"; sleep 2
$ADB shell "am start -n $PKG/.MainLightIcon" >/dev/null 2>&1; sleep 12
ensure_drawer || true
P=$(bep '插件管理'); tap "$P"; sleep 9; d

echo "[1] 插件页"
LOGB=$(bep '日志'); [ -n "$LOGB" ] && ok "「日志」按钮可见" || bad "找不到「日志」按钮"
t | grep -qE '^(去广告|签名|汉化|工具|其他) ?\([0-9]+\)' && ok "分类分组标题存在（$(t | grep -m1 -oE '^(去广告|签名|汉化|工具|其他) ?\([0-9]+\)')）" || bad "没有分组标题"

$ADB shell "$S 'rm -f /sdcard/Download/mtvip-*.log /sdcard/MT2/plugins.csv'"
tap "$LOGB"; sleep 4
N=$($ADB shell "su -c 'ls /sdcard/Download/mtvip-*.log 2>/dev/null | wc -l'" | tr -d '\r ')
[ "${N:-0}" -ge 1 ] && ok "日志已导出（$(basename "$($ADB shell "su -c 'ls /sdcard/Download/mtvip-*.log 2>/dev/null | tail -1'" | tr -d '\r')")）" || bad "日志未导出"

EB=$(bep '导出'); tap "$EB"; sleep 5
H=$($ADB shell "su -c 'head -1 /sdcard/MT2/plugins.csv 2>/dev/null'" | tr -d '\r')
case "$H" in
  *category*frozen*) ok "CSV 表头含 category,frozen";;
  *) bad "CSV 表头异常: $H";;
esac

CB=$(bep '分类')
if [ -z "$CB" ]; then
  $ADB shell "$S 'input swipe 950 400 150 400 300'" >/dev/null 2>&1; sleep 2; d
  CB=$(bep '分类')
  [ -n "$CB" ] && ok "「分类」按钮可见（横滑后）" || bad "找不到「分类」按钮（横滑后仍无）"
else
  ok "「分类」按钮可见"
fi

echo "[2] 已安装应用页"
$ADB shell "$S 'am force-stop $PKG'"; sleep 2
$ADB shell "am start -n $PKG/.MainLightIcon" >/dev/null 2>&1; sleep 12
ensure_drawer || true
A=$(bep '已安装应用'); tap "$A"; sleep 9; d
check_btn(){ if [ -n "$(bep "$1")" ]; then ok "「$1」按钮可见"; else
    $ADB shell "$S 'input swipe 950 400 150 400 300'" >/dev/null 2>&1; sleep 2; d
    [ -n "$(bep "$1")" ] && ok "「$1」按钮可见（横滑后）" || bad "找不到「$1」按钮"
  fi; }
check_btn "排序:名称"
check_btn "卸载"
check_btn "冻结"
t | grep -q 'YG 列表' && ok "注入列表生效" || bad "列表未注入"

echo "[3] 设置面板"
$ADB shell "$S 'am force-stop $PKG'"; sleep 2
$ADB shell "am start -n $PKG/.MainLightIcon" >/dev/null 2>&1; sleep 12
ensure_drawer || true
P=$(bep '插件管理'); tap "$P"; sleep 9; d
UPD=""
for i in 1 2 3; do
  SB=$(bep '设置'); tap "$SB"; sleep 3; d
  UPD=$(bep '检查更新')
  [ -n "$UPD" ] && break
done
[ -n "$UPD" ] && ok "「检查更新」按钮可见" || bad "找不到「检查更新」按钮"

echo
echo "RESULT: pass=$PASS fail=$FAIL"
[ "$FAIL" -eq 0 ] && echo "ALL GREEN" || echo "HAS FAILURES"
