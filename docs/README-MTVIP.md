# MT 管理器 2.26.12 — VIP 解锁模块（com.yg.mtvip）

目标机：红米 Note 9（Android 12，Magisk + Zygisk Next 1.5.2 + LSPosed 2.2.1 API102）
目标应用：bin.mt.plus 2.26.12 (26120347)，官方 base.apk sha256 c33d39cc…

## 1. 它解决了什么

| 需求 | 结果 |
|---|---|
| 已安装应用列表可用 | 85 行真实条目（VIP 态下原本恒为空） |
| VIP 生效 | 无「开通会员」横幅，账号 love00179310，永久会员 |
| 文件浏览器可用 | 文件夹 21 / 文件 518 |
| 点「用户信息」不崩 | pid 不变，显示 永久会员 + 注册时间 4068-08-09 |

## 2. 为什么原本一开 VIP 列表就空

门类 l.᩸᩻֡（VA 起始 0x2a268c）的 isVip 一旦为真，应用列表数据管线会走 VIP 专用分支去读 <files>/data；该文件只存在于服务器账号体系，本地没有 → IOException → 两个加载器根本不构造 → 列表恒空。

IG5 仿真结论（VA = 文件偏移 + 0x100000）：门函数在零 TLS 页 + 零/0xFF data 镜像下 763 条指令后返回 0x0；非均匀镜像跑 >10 万步不返回。即 VIP 只能由运行时状态注入，纯静态补丁必然翻车。

## 3. 实现（三件事，缺一不可）

1) 门方法全量改写：11 个 native 方法 —— 6×()Z→TRUE、3×()J→2100-01-01、2×()String→love00179310 / VIP；()V 不动。
2) GUARD 旁路：对应用列表缓存读取器 l.۬᩸᩶ 的全部方法挂钩，进入置 TRUE / finally 复位；门在被 GUARD 时返回原生值 → 数据管线走原生分支，避开 <files>/data 校验。
3) 启动自愈：handleLoadPackage 里删除陈旧的 <files>/data（VIP 态下会被写坏，导致下次启动文件列表 0/0）。
4) 资源守卫生（第 9 轮加）：hook Resources.getString/getText(int)，仅当入参为 -1 返回 "VIP"。修复「用户信息」崩溃 —— 根因是 Resources$NotFoundException: String resource ID #0xffffffff（合成账号类型→无效资源 id，在 onAnimationStart 抛出）。

## 4. 构建与部署

    bash _mt_re/module/build.sh            # 输出 _mt_re/module/MTVipUnlock-v1.0.apk
    adb push _mt_re/module/MTVipUnlock-v1.0.apk /data/local/tmp/mod.apk
    adb shell su -c 'pm install -r -d /data/local/tmp/mod.apk'
    adb shell su -c 'sh /data/adb/modules/zygisk_lsposed/lspctl module enable com.yg.mtvip --user 0'
    adb shell su -c 'sh /data/adb/modules/zygisk_lsposed/lspctl scope add com.yg.mtvip bin.mt.plus --user 0'
    adb shell su -c reboot

要点：legacy 模块必须在 AndroidManifest 声明 xposedmodule/xposeddescription/xposedminversion=93，并有 assets/xposed_init；手改 modules_config.db 会被 LSPosed 开机清理，必须用 lspctl。

## 5. 验收

    bash _mt_upg/verify_all.sh

跑完应输出 pass=8 fail=0 / ALL GREEN。已覆盖三种状态：常态、完整重启后、pm clear 全新数据（首启自动点「用户信息协议」的「已阅读并同意」）。

## 6. 回退

    adb shell su -c 'sh /data/adb/modules/zygisk_lsposed/lspctl module disable com.yg.mtvip --user 0'
    adb shell su -c reboot

libmtprotect.so 全程未被修改（sha256 11206ccf…），回退后即原生行为。

## 7. 已知边界

- 只针对 bin.mt.plus 2.26.12 (26120347)；换版本需重新定位门类与缓存读取器。
- 模块依赖 LSPosed 注入；若 LSPosed 升级导致注入失败，先 `lspctl module show com.yg.mtvip` 确认 enabled + scope。
- IG5 侧的 io-transform 凭证（app-observe receipt）本机不可产出，与模块功能无关。