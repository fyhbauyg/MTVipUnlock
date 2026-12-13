#!/bin/bash
# 总验收：verify_all（14 项）+ features_test（10 项），跑完给一个合计
cd "$(dirname "$0")"
P=0; F=0
run(){
  local name="$1"; shift
  echo
  echo "######## $name ########"
  local outf="/tmp/acc-$$-$name.log"
  bash "$@" 2>&1 | tee "$outf"
  local p f
  p=$(grep -oE 'pass=[0-9]+' "$outf" | tail -1 | cut -d= -f2)
  f=$(grep -oE 'fail=[0-9]+' "$outf" | tail -1 | cut -d= -f2)
  P=$((P + ${p:-0})); F=$((F + ${f:-0}))
  rm -f "$outf"
}
ADB=/c/WINDOWS/platform-tools/adb.exe
$ADB shell "su -c 'am force-stop bin.mt.plus'" >/dev/null 2>&1
sleep 3
run verify_all ./verify_all.sh
run features ./features_test.sh
echo
echo '=============================='
echo "TOTAL: pass=$P fail=$F"
if [ "$F" -eq 0 ]; then echo 'ACCEPT: ALL GREEN'; else echo 'ACCEPT: HAS FAILURES'; fi