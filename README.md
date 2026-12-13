# mtvip —— MT 管理器 VIP 解锁模块（LSPosed）

面向 `bin.mt.plus` 2.26.12（26120347）的 LSPosed 模块：解锁会员 + 把「已安装应用」「插件管理」两个页面换成自建实现，全部逻辑在模块内完成，不依赖电脑、不需要 python/adb 常驻。

当前版本 **1.16.0**（versionCode 260，包名 `com.yg.mtvip`）。

## 目录

    mtvip/
      module/                      模块源码与构建
        AndroidManifest.xml        legacy xposed 元数据（xposedminversion=93）
        java/com/yg/mtvip/
          MTVipModule.java         入口：门类 hook、页面注入、日志、自愈
          DexScan.java             dex 解析（string_ids/type_ids/class_defs）找门类
          YgList.java              注入的「已安装应用」页
          PluginLocal.java         注入的「插件管理」页（本地插件中心）
        meta/assets/xposed_init    指向 com.yg.mtvip.MTVipModule
        build.sh                   aapt2 → javac → d8 → zip → zipalign → apksigner（set -e）
      scripts/
        deploy.sh                  安装 + lspctl enable/scope + 重启
        verify_all.sh              14 项验收（模块注入/文件列表/VIP/账号/用户信息/注入列表/崩溃）
        features_test.sh           10 项功能抽查（日志导出/CSV 列/分类分组/列表三按钮/检查更新）
        fresh_machine_test.sh      pm clear 后从零走一遍（模拟新机器）
        diagnose.sh               一键诊断：设备/模块/MT 版本、门类日志、自证、崩溃计数、配置
                                  （加 -r 会再重启 MT 抓一次并对比，区分偶发/稳定复现）
        archive/                   历史一次性探针脚本（dex/注入调试期产物，仅存档）
      docs/                        EVIDENCE.md（含版本时间线）/ SOLUTION.md / DEX-NOTES.md / 截图
      CHANGELOG.md                 版本线

## 安装（手机端）

1. 装 LSPosed（Zygisk 版）并重启；
2. 安装 `MTVipUnlock-x.y.z.apk`；
3. LSPosed 管理器 → 模块 → 勾选「MT 管理器」（作用域只选 `bin.mt.plus`，**不要**勾系统框架）；
4. 强制停止 MT 再打开（或重启手机）。

装好后：侧栏头像显示「永久会员」+ 注册时间；「已安装应用」页变成自建列表；「插件管理」变成插件中心。
回滚：LSPosed 里取消勾选 → 重启，或见文末命令。

## 构建 / 部署 / 验收

    bash module/build.sh        # 产物 module/MTVipUnlock-v1.0.apk
    bash scripts/deploy.sh      # 部署 + 重启（会重启手机）
    bash scripts/verify_all.sh  # 只验收，不动系统

## 功能

### 1. VIP
- 门类 11 个 native 方法改写：`6×()Z → true`、`3×()J → 4102444800000`（2100-01-01）、`2×()String → "love00179310" / "VIP"`，`()V` 不动。
- 资源守卫：`Resources.getString/getText(int)` 入参 -1 返回 `"VIP"`，修掉「用户信息」的 `Resources$NotFoundException: String resource ID #0xffffffff` 崩溃。
- 启动自愈：清掉 VIP 态下被写坏的 `<files>/data`，避免下次启动文件列表 0/0。

### 2. 已安装应用页（自建列表）
- 按**页面内容**判定（同时出现「已安装应用」+「用户应用/系统应用」即命中），不认混淆类名。
- 搜索（命中字符标黄）、用户/系统/全部 筛选、排序（名称/大小/版本三态）。
- 点=启动应用；长按=详情（复制包名 / 应用信息）。
- 「卸载」多选批量卸载、「冻结」多选 `pm disable-user`（已冻结的则 `pm enable`）。

### 3. 插件管理页（本地插件中心）
- 扫描 `/sdcard/MT2/plugins`、`/sdcard/Android/data/bin.mt.plus/files/plugins`、`/sdcard/Download`、`/sdcard/MT2`。
- 排序、搜索、点=安装、长按=复制路径。
- 「全装」批量安装；「更新」只列可升级项（本地 versionCode > 已装）。
- 「分类」全部/去广告/签名/汉化/工具/其他，列表按分类分组显示小标题。
- 「导出」写 CSV 到 `/sdcard/MT2/plugins.csv`：`file,path,size,label,package,version,category,frozen`。
- 「原版」：临时旁路注入 20 秒，让 MT 走真实服务器下插件。

### 4. 日志
- 所有模块日志同时写入 `/sdcard/MT2/mtvip.log`（时间戳 + pid），超过 512KB 改名 `mtvip.log.1`。
- 插件页「日志」按钮：点=导出到 `/sdcard/Download/mtvip-<时间>.log`；长按=复制最近 20 行到剪贴板。

### 5. 在线更新（手动、只提示）
- 插件页「设置」→「检查更新」（平时不联网，点了才发一次请求）。
- 读 conf 的 `updateRepo=owner/repo`，请求 GitHub `releases/latest`，比对 versionName。
- 有新版：提示「发现新版本 vX」，按钮变「去下载」；点它只用 `ACTION_VIEW` 打开 release 页，**不自动下载安装**。

## 已知限制与兼容性

**实测环境**（下表之外均为推断，未逐版验证）：

| 项 | 值 |
| --- | --- |
| MT 管理器 | 2.26.12（versionCode 26120347） |
| 系统 | Android 12（Redmi Note 9 / M2007J22C） |
| 框架 | LSPosed 2.2.1(7912) + Zygisk Next 1.5.2，Magisk root |
| 验收 | `scripts/accept.sh` 24 项全绿（14 + 10） |

**没验证过的地方**：

- 其它 MT 版本：靠 `DexScan` 指纹找门类 + 四层阈值放宽 + 多候选试挂兜底，逻辑上适配，但没有逐版实测；换版本后建议先看日志 `gate scan level` / `hooks=` / `selfcheck`。
- 其它机型的 OEM 系统：状态栏、抽屉位置不同，`scripts/` 里的坐标是这台机器的，脚本需按你的机型调坐标。
- 非 root 环境：卸载 / 冻结功能走 `su`，没有 root 就用不了（VIP 与列表注入本身不需要 root，只要 LSPosed）。

**边界**：

- 只改内存里的返回值，不碰 MT 的 `base.apk`、不碰 `libmtprotect.so`、不改任何文件校验；关掉模块即恢复原状。
- 模块自身不联网；只有你点「设置 → 检查更新」那一刻才请求一次 GitHub API。
- 插件页的「原版」按钮会临时放行注入 20 秒，让 MT 走真实服务器；超时自动恢复。
- 仓库暂时没有 Release 时，检查更新会明确提示「仓库还没有发布 Release（404）」。
## 配置（`/sdcard/MT2/mtvip.conf`，键值行）

    injectList=off      # 不注入「已安装应用」页，用 MT 原生列表（门值在该页自动回原生）
    injectPlugin=off    # 不注入插件页，用 MT 原生插件页
    dex=off             # 关掉「Dex/APK 页门值回原生」（排障用，日常别关）
    gate=stock          # 全部门回原生值（临时关 VIP）
    updateRepo=owner/repo   # 检查更新用

不建这个文件就是全默认（两个页面都注入、VIP 生效、更新检查需先配 updateRepo）。
配置也可以在插件页「设置」面板里点开关改写。

## 版本自适应

- **门类**：`DexScan` 解析 `classes*.dex`（string_ids/type_ids/class_defs）拿到全部 32,621 个类名 → 反射筛「非 ASCII 短类名」→ 按方法签名指纹打分（native ≥ 8 且 Z ≥ 4 且 J ≥ 2 且 String ≥ 2）选中。
- **页面**：按文本判定，不认类名。
- **列表**：`APP_LIST_ACTIVE` 期间门返回原生值，换版本同样成立。

## 验收项说明（`scripts/verify_all.sh`，14 项）

每项都写清「断言什么」和「失败先看哪里」。跑法：`bash scripts/accept.sh`（含 features_test 共 24 项）。

| # | 检查 | 断言 | 失败先看 |
| --- | --- | --- | --- |
| 0a | dex 扫描 | 日志有 `dex classes scanned` | MT 没启动 / `DexScan` 拿不到 apk 路径 |
| 0b | 门类候选 | 日志有 `gate candidate` | 阈值太严，看 `gate scan level` 到第几层 |
| 0c | 门方法挂载 | `VIP hooks installed: 11` | 数字变小=新版方法数变了，看 `hooks=` 那行 |
| 0d | 列表旁路 | 日志有 `app-list guard installed` | 缓存读取类没匹配上，列表会走 VIP 分支 |
| 0e | 资源守卫 | 日志有 `resources guard installed` | 缺了会导致「用户信息」崩（`String resource ID #0xffffffff`） |
| 1 | 文件浏览器 | 首页出现 `文件夹: N`，且 `文件` > 0 | `文件: 0` 说明 VIP 态把缓存写坏；启动自愈应清掉 `<files>/data` |
| 2a | 抽屉 | 点左上角能打开侧栏 | 坐标随机型变，脚本里是这台机器的 |
| 2b | VIP 横幅 | 不出现「开通会员」 | 门方法没生效，回看 0b/0c |
| 2c | 账号 | 显示 `love00179310` | String 门没挂上（返回账号的那个） |
| 3a | 进程稳定 | 打开「用户信息」前后 pid 不变 | pid 变了=崩溃重启，看 `logcat -b crash` |
| 3b | 会员类型 | 显示「永久会员」 | 资源守卫缺失或 String 门返回异常 |
| 3c | 注册时间 | 显示「注册时间」 | 同上，通常是资源 id 为 -1 的崩溃前兆 |
| 4 | 已安装应用 | 注入列表行数 > 5（页面含 `YG 列表`） | 行数 0 看注入判定（文本特征）或 `injectList=off` 是否被写上 |
| 5 | 崩溃 | crash buffer 里 FATAL 计数为 0 | 有 FATAL 就看 `diagnose.sh` 抓的最近 12 行日志 |

> 坐标、包名、机型相关的地方集中在脚本开头（`Z=`、`PKG=`、抽屉坐标 `75 145` / `60 110`），换机先改这几处。
## 功能抽查说明（`scripts/features_test.sh`，10 项）

补 `verify_all` 没覆盖的功能面；按钮类断言抓不到时会先横滑再抓一次。

| # | 检查 | 断言 | 失败先看 |
| --- | --- | --- | --- |
| 1a | 日志按钮 | 插件页出现「日志」 | 按钮被挤出屏（工具栏是横滑的），先 swipe 再抓 |
| 1b | 分类分组 | 列表出现 `其他 (11)` 这类小标题 | 分类=某一个时是平铺（不分组），属正常 |
| 1c | 日志导出 | `/sdcard/Download/mtvip-*.log` 存在 | 权限或目录问题；看日志里 `plugin: log export` |
| 1d | CSV 表头 | 含 `category,frozen` | 版本低于 1.12 不会有两列 |
| 1e | 分类按钮 | 横滑后能看到「分类」 | 详见 1a 的横滑说明 |
| 2a | 排序按钮 | 出现 `排序:名称` | YgList 未注入（说明列表页注入没生效） |
| 2b | 卸载按钮 | 出现「卸载」 | 同上 |
| 2c | 冻结按钮 | 出现「冻结」 | 版本低于 1.11 没有这个按钮 |
| 2d | 注入列表 | 页面含 `YG 列表` | 行数 0 时看 `injectList` 是否为 off |
| 3a | 检查更新 | 设置面板展开后出现「检查更新」 | 展开动画慢；脚本已重试 3 次 |

> 这 10 项和 `verify_all` 的 14 项合计 24 项，`scripts/accept.sh` 一次跑完。
## 验收输出示例

    [0] 模块注入 / xposed_init / 资源守卫
    [1] 文件浏览器（文件夹/文件计数）
    [2] 抽屉 + VIP（无「开通会员」+ 账号）
    [3] 用户信息（进程未重启 / 永久会员 / 注册时间）
    [4] 已安装应用（注入列表行数）
    [5] 崩溃检查（无 MT FATAL）

最近一次：`pass=14 fail=0  ALL GREEN`。

## 回退

    adb shell su -c 'sh /data/adb/modules/zygisk_lsposed/lspctl module disable com.yg.mtvip --user 0'
    adb shell su -c reboot
