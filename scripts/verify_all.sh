#!/bin/bash
# MT 2.26.12 VIP 模块 —— 一键验收（状态归一 + 重试 + 日志断言）
ADB=/c/WINDOWS/platform-tools/adb.exe
S="su -c"
DUMP=/data/local/tmp/va.xml
Z=/c/Users/congge/Documents/dsh/z.xml
pass=0; fail=0
ok()  { echo "  [PASS] $1"; pass=$((pass+1)); }
bad() { echo "  [FAIL] $1"; fail=$((fail+1)); }
dumpz() { $ADB shell "uiautomator dump $DUMP >/dev/null 2>&1; cat $DUMP" > "$Z" 2>/dev/null; }
txt()  { tr '<' '\n' < "$Z" | grep -o 'text="[^"]\{1,\}"' | sed 's/text="//;s/"$//'; }
bnd()  { tr '<' '\n' < "$Z" | grep "$1" | head -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' '; }
bndw() { tr '<' '\n' < "$Z" | grep -F "text=\"$1\"" | tail -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' '; }
tapb() { [ -z "$1" ] && return 1; set -- $1; $ADB shell "$S 'input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 ))'" >/dev/null 2>&1; }
back() { $ADB shell "$S 'input keyevent 4'" >/dev/null 2>&1; sleep 1; }

$ADB shell "$S 'settings put system accelerometer_rotation 0; settings put system user_rotation 0'" >/dev/null 2>&1
sleep 1

fresh_app() {
  $ADB shell "$S 'am force-stop com.congge.musewrite'" >/dev/null 2>&1
  $ADB shell "$S 'am force-stop bin.mt.plus'" >/dev/null 2>&1
  sleep 2
  $ADB shell "monkey -p bin.mt.plus -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"
  sleep 15
  dumpz
  if txt | grep -q '用户协议'; then
    for k in 1 2 3; do
      B=$(bndw '已阅读并同意'); [ -z "$B" ] && B=$(bnd '同意并继续'); [ -z "$B" ] && B=$(bnd '同意')
      [ -n "$B" ] && { tapb "$B"; sleep 3; dumpz; }
      txt | grep -q '用户协议' || break
      $ADB shell "$S 'input tap 849 2144'" >/dev/null 2>&1; sleep 3; dumpz
      $ADB shell "$S 'input swipe 500 1600 500 900 300'" >/dev/null 2>&1
      sleep 2; dumpz
    done
  fi
  for i in 1 2 3; do
    txt | grep -q '文件夹:' && break
    back
    dumpz
  done
}
fresh_app

echo "[0] 模块注入（日志断言）"
L=$($ADB shell "su -c 'grep -h -oE \"MTVIP: (dex classes scanned|gate candidate|VIP hooks installed|app-list guard installed|resources guard installed|activity injector installed).*\" /data/adb/lspd/log/modules_*.log | tail -8'" | tr -d '\r')
echo "$L" | grep -q 'dex classes scanned'          && ok "dex 扫描（版本自适应）"        || bad "没有 dex 扫描日志"
echo "$L" | grep -q 'gate candidate'               && ok "按签名找到门类候选"            || bad "没有门类候选日志"
echo "$L" | grep -q 'VIP hooks installed: 11'      && ok "VIP 门方法 11 个已挂"          || bad "门方法挂载数异常"
echo "$L" | grep -q 'app-list guard installed'     && ok "列表旁路已挂"                  || bad "列表旁路未挂"
echo "$L" | grep -q 'resources guard installed'    && ok "资源守卫已挂（防用户信息崩）"  || bad "资源守卫未挂"

echo "[1] 文件浏览器"
for i in 1 2 3 4 5; do
  dumpz
  if txt | grep -q '文件夹:'; then break; fi
  sleep 2
  back
done
F=$(txt | grep -m1 '文件夹:')
case "$F" in
  *"文件: 0"*) bad "文件列表为空 ($F)";;
  *"文件夹:"*) ok "$F";;
  *) bad "未取到文件计数";;
esac

echo "[2] VIP 状态 / 账号"
fresh_app
opened=0
for try in 1 2 3; do
  $ADB shell "$S 'input tap 75 145'" >/dev/null 2>&1; sleep 3; dumpz
  if ! txt | grep -q '本地'; then
    $ADB shell "$S 'input tap 60 110'" >/dev/null 2>&1; sleep 3; dumpz
  fi
  if txt | grep -q '本地'; then opened=1; break; fi
done
[ "$opened" = "1" ] && ok "抽屉已打开" || bad "抽屉打不开"
txt | grep -q '开通会员' && bad "出现「开通会员」横幅" || ok "无「开通会员」横幅"
txt | grep -q 'love00179310' && ok "账号 love00179310 显示" || bad "账号未显示"

echo "[3] 用户信息（不崩溃 + 到期）"
ensure_drawer() {
  for i in 1 2 3; do
    dumpz
    txt | grep -q '本地' && return 0
    $ADB shell "$S 'input tap 75 145'" >/dev/null 2>&1; sleep 3; dumpz
    txt | grep -q '本地' && return 0
    $ADB shell "$S 'input tap 60 110'" >/dev/null 2>&1; sleep 3; dumpz
  done
  return 1
}

open_sheet() {
  for t in 1 2 3; do
    AC=$(bnd 'love00179310')
    [ -n "$AC" ] && tapb "$AC"
    sleep 6; dumpz
    U=$(bnd '用户信息'); [ -n "$U" ] && return 0
    $ADB shell "$S 'input tap 246 160'" >/dev/null 2>&1
    sleep 6; dumpz
    U=$(bnd '用户信息'); [ -n "$U" ] && return 0
  done
  return 1
}
ensure_drawer || true
U=""
open_sheet || true
if [ -z "$U" ]; then bad "抽屉里找不到「用户信息」"; else
  P1=$($ADB shell "pidof bin.mt.plus" | tr -d '\r')
  for try in 1 2 3 4; do
    dumpz
    U=$(bnd '用户信息')
    [ -z "$U" ] && break
    set -- $U
    CX=$(( ($1+$3)/2 )); CY=$(( ($2+$4)/2 + (try-1)*6 ))
    $ADB shell "$S 'input tap $CX $CY'" >/dev/null 2>&1
    sleep 5; dumpz
    txt | grep -q '永久会员' && break
  done
  P2=$($ADB shell "pidof bin.mt.plus" | tr -d '\r')
  [ -n "$P2" ] && [ "$P1" = "$P2" ] && ok "进程未重启 (pid $P2)" || bad "进程变化 $P1 -> $P2"
  txt | grep -q '永久会员'  && ok "显示「永久会员」"  || { bad "未显示会员类型"; echo "    screen: $(txt | head -8 | tr '\n' '|')"; }
  txt | grep -q '注册时间'  && ok "显示「注册时间」"  || bad "未显示注册时间"
  back; back
fi

echo "[4] 已安装应用（注入列表）"
fresh_app
back; back
ensure_drawer || true
A=""
for try in 1 2 3 4; do
  dumpz
  A=$(bnd '已安装应用')
  [ -n "$A" ] && break
  ensure_drawer || true
  back
done
if [ -z "$A" ]; then bad "找不到「已安装应用」入口"; else
  tapb "$A"; sleep 8; dumpz
  if txt | grep -q 'YG 列表'; then
    R=$(txt | grep -cE '  ·  [0-9]')
    [ "$R" -gt 5 ] && ok "注入列表生效（$R 行可见）" || bad "注入列表行数异常 ($R)"
  else
    R=$(txt | grep -c 'bin.mt.plus')
    [ "$R" -gt 10 ] && ok "MT 原生列表 $R 行" || bad "列表为空或未注入"
  fi
fi

echo "[5] 崩溃检查"
N=$($ADB shell "logcat -d | grep -c 'Process: bin.mt.plus'" | tr -d '\r')
[ "$N" = "0" ] && ok "无 MT FATAL" || bad "存在 $N 条 MT FATAL"

echo
echo "RESULT: pass=$pass fail=$fail"
[ "$fail" = "0" ] && echo "ALL GREEN" || echo "HAS FAILURES"
