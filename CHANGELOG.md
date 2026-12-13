# MT VIP Unlock 变更记录

## 日志速查（版本 → 该去日志里看什么）

日志文件：`/sdcard/MT2/mtvip.log`（插件页事件前缀 `plugin:`，模块事件无前缀）。

| 版本 | 日志特征 | 含义 |
| --- | --- | --- |
| 1.2.0 | `dex classes scanned: N` → `gate class = …` → `VIP hooks installed: 11` | 版本自适应找门类并挂载 |
| 1.5.0 | `plugin: log export` / 无（导出写文件） | CSV 导出 |
| 1.6.0 | `conf: …` | 读取配置开关 |
| 1.14.0 | 任意行带 `MM-dd HH:mm:ss.SSS [pid]` | 日志落盘（含 pid，能分清进程） |
| 1.15.0 | `plugin: log export -> 已导出 → /sdcard/Download/mtvip-*.log` | 日志按钮导出 |
| 1.16.0 | `plugin: update check(<repo>) -> …` | 检查更新结果 |
| 1.17.0 | `gate candidate <类> hooks=N matched=…` | 多候选逐个试挂，N 为挂上的方法数 |
| 1.18.0 | `gate scan level 0..3` | 在哪一层阈值找到候选（0 最严） |
| 1.19.0 | `gate selfcheck: Z=.. J=.. S=.. total=..` | 30 秒后门方法被调用次数（total>0 才算真生效） |
| 1.20.0 | `gate selfcheck detail: ᩵=.., ֡=.. …` | 方法级明细，看出哪几个是被业务真调用的 |
| 1.21.0 | `update check(fyhbauyg/MTVipUnlock)` | 默认仓库 |
| 1.22.0 | `plugin: update check(...) -> 仓库还没有发布 Release（404），发版后再试` | 无 Release 时的友好提示 |

现场排查顺序：`gate scan level` → `hooks=` → `selfcheck total` → 若都正常但界面没生效，看 `gate … from <调用栈>` 那几行。
## 1.22.0（当前）

- 插件页的事件（检查更新结果、日志导出）改为同时写入 /sdcard/MT2/mtvip.log，前缀 plugin:，不再只进 Xposed 日志——手机上直接就能看到更新检查的成败原因。
- 仓库还没有 Release 时给出人话提示「仓库还没有发布 Release（404），发版后再试」，不再是裸异常；实测日志：plugin: update check(fyhbauyg/MTVipUnlock) -> 仓库还没有发布 Release（404），发版后再试。
- 版本号 1.22.0 / versionCode 320。

## 1.21.0

- 检查更新的默认仓库改为 `fyhbauyg/MTVipUnlock`（公开仓库已建立并推送源码/脚本/文档），不再需要手动写 updateRepo 才能用。
- 仓库地址：https://github.com/fyhbauyg/MTVipUnlock
- 版本号 1.21.0 / versionCode 310。

## 1.20.0

- 运行期自证细化到方法级：每个门方法各带一个调用计数，selfcheck 时按次数倒序打印前 8 名（如 ᩵=13, ֡=9, ۜ=2 …），挂上 11 个方法时可看出哪几个真被业务调用、哪几个是空挂。
- 版本号 1.20.0 / versionCode 300。

## 1.19.0

- 新增运行期自证：门类的 Z/J/S 三类方法各带调用计数，启动 30 秒后写一条 gate selfcheck 日志，total>0 即证明门方法确实被业务调用（hook 生效），否则提示可能没生效，用来排除「挂上了但没走到」的假阳性。
- 实测：gate selfcheck: Z=22 J=2 S=3 total=27（门方法已被业务调用，hook 生效）。
- 版本号 1.19.0 / versionCode 290。

## 1.18.0

- 门类扫描改为**四层渐进放宽**：先用最严指纹（natives≥8/Z≥4/J≥2/S≥2），找不到就用 6/3/1/1、4/2/1/1、2/2/0/1 逐层放宽，一旦某层出现候选就停止。配合 1.17 的多候选试挂，MT 大改混淆结构时也能落到门类上。
- 日志新增 `gate scan level N`，可看出是在第几层找到候选。
- 实测：`gate scan level 0` → `gate ranked candidates: 1` → `hooks=11 matched=true`，验收 pass=14 fail=0。
- 版本号 1.18.0 / versionCode 280。

## 1.17.0

- 门类发现改为**多候选 + 逐个试挂**：DexScan 按指纹打分后返回排序候选列表，依次尝试 hook，第一个挂到 ≥5 个方法就采纳；全挂不上才回退到已知类名。换版本时即使首候选不是门类也能自动换下一个，不再一次性赌死。
- 日志新增 `gate ranked candidates: N` 与 `gate candidate <类> hooks=N matched=…`，可直接看出走了哪个候选、挂上几个方法。
- 实测：`gate ranked candidates: 1` → `hooks=11 matched=true`，验收 pass=14 fail=0。
- 版本号 1.17.0 / versionCode 270。

## 1.16.0

- 检查更新的结果同时写一条 Xposed 日志（MTVIP: update check(<repo>) -> ...），便于排查网络/解析问题。
- 实测（updateRepo=Xposed-Modules-Repo/top.hookvip.pro）：点击后按钮变为「去下载」，说明 GitHub API 请求、tag 解析与版本比较链路都通。
- 版本号 1.16.0 / versionCode 260。

## 1.15.0

- 插件页新增「日志」按钮（放在最左，免滑动）：点一下把 /sdcard/MT2/mtvip.log 导出到 /sdcard/Download/mtvip-<时间>.log 并提示路径；长按复制最近 20 行到剪贴板。实测导出 105091 字节。
- 设置面板新增「检查更新」（手动触发，平时不联网）：读取 conf 的 updateRepo=owner/repo，请求 GitHub releases/latest 比对版本；有新版时按钮变「去下载」，只打开 release 页，不自动下载安装。未配置 repo 时提示如何写。
- 版本号 1.15.0 / versionCode 250。

## 1.14.0

- 模块日志同步落盘：所有 MTVIP 日志同时写入 /sdcard/MT2/mtvip.log（带时间戳与 pid），超过 512KB 自动改名为 mtvip.log.1 重写；用 MT 的文件浏览器直接打开即可看现场，不需要电脑。
- 纯数据改动，界面无变化。
- 版本号 1.14.0 / versionCode 240。

## 1.13.0

- 插件页列表改为**分类分组显示**（按你选定的方案 A）：分类=全部时，列表里插入蓝色小标题，如「其他 (11)」，其下跟随该分类的 APK；分类=某一个时仍是过滤后的平铺列表。
- 实测：显示 11 / 共 11 · 分类:全部 → 标题行「其他 (11)」+ 11 条 APK。
- 版本号 1.13.0 / versionCode 230。

## 1.12.0

- 插件页导出的 CSV 增加 frozen 列（1=该包当前被 pm disable-user 冻结）：一次性读取 pm list packages -d 后在导出时标注，实测表头为 file,path,size,label,package,version,category,frozen。
- 纯数据改动，界面无变化。
- 版本号 1.12.0 / versionCode 220。

## 1.11.0

- 已安装应用页新增「冻结」：多选后执行 pm disable-user（已冻结的则执行 pm enable），用来停用不用的系统/第三方应用；实测命令行路径 new state: disabled-user → enabled 往返正常。
- 插件页导出的 CSV 增加 category 列（全部/去广告/签名/汉化/工具/其他），实测首行 file,path,size,label,package,version,category。
- 版本号 1.11.0 / versionCode 210。

## 1.10.0

- 插件中心新增「分类」过滤：全部 / 去广告 / 签名 / 汉化 / 工具 / 其他，按文件名与 APK 标签里的关键词归类；状态行显示当前分类与命中数量（实测 全部=11，去广告=0）。
- 工具栏按钮改短标签（排序 / 原版 / 全装 / 导出 / 设置 / 更新 / 分类），七个按钮全部可见。
- 版本号 1.10.0 / versionCode 200。

## 1.9.0

- 已安装应用页搜索命中高亮：命中的字符标成黄色（#FFD54F），实测搜 mt 时「MT VIP Unlock」「MT管理器」里的 MT 均为黄色（截图 docs/search_hl.png）。
- 搜索/筛选/排序变化后列表自动回到顶部（list.setSelection(0)）。
- 版本号 1.9.0 / versionCode 190。

## 1.8.0

- 已安装应用页新增「排序」按钮：名称 → 大小 → 版本号 三态切换，状态行同步显示当前排序（实测按钮与文案都随点击变化）。
- 列表页工具栏也改为横向可滚动，卸载按钮不再被挤压。
- 版本号 1.8.0 / versionCode 180。

## 1.7.0

- 插件中心新增「可更新」过滤：对比本地 APK 的 versionCode 与已安装版本，只列出能升级的（按钮在「全部 / 可更新」间切换）；状态行同时显示「可更新 N」。过滤后点「全装」等于「一键升级全部」。
- 工具栏改为横向可滚动（HorizontalScrollView），7 个按钮不再挤掉标题。
- 版本号 1.7.0 / versionCode 170。

## 1.6.0

- 插件中心新增 **「设置」**：页内展开四个开关——列表注入 / 插件注入 / DEX兼容 / VIP，点一下即改写 `/sdcard/MT2/mtvip.conf`（实测点「列表注入」后文件变为 `injectList=off`），不用再手改文件。
- 版本号 1.6.0 / versionCode 160。

## 1.5.0

- 插件中心（本地）新增 **「导出」**：把当前列表写成 CSV 到 `/sdcard/MT2/plugins.csv`（列：file,path,size,label,package,version；含引号/逗号转义），Toast 提示行数与路径。实测导出 991 字节、首行为表头、随后为真实条目。
- 版本号 1.5.0 / versionCode 150。

## 1.4.0

- 已安装应用页新增 **「卸载」多选批量卸载**：点「卸载」进入选择模式 → 逐个点选应用（Toast 显示已选数量）→ 点「执行」用 root `pm uninstall` 逐个卸载，结束 Toast「成功 N · 失败 M」，日志 `MTVIP: uninstall(<pkg>) ok=…`；卸载完自动刷新列表。
- 版本号 1.4.0 / versionCode 140。

## 1.3.0

- 插件中心（本地）新增 **「全装」**：一键把当前列表里的本地 APK 逐个 root 安装，结束时 Toast 汇总「成功 N · 失败 M」，日志逐条记录 `MTVIP: batch install(<file>) ok=true/false`。
- 版本号 1.3.0 / versionCode 130。

## 1.2.0

### 反编译
- **Dex编辑器++ 现在可用**（VIP 开启状态下实测进入编辑器：`Dex编辑器++｜临时工程｜浏览｜最近｜搜索｜常量｜android.meta｜androidx｜bin.mt｜com｜java｜l｜`）。
- 根因与修法：MT 的 Java 反编译是本地的（内置 jadx），之前失败是①我们伪造的 VIP 值让 MT 走了需要真实会话的分支；②测试样本是 `dex\n039`，MT 解析器不认（`bad magic value: 64 65 78 0a 30 33 39 00`）。
- 新增 `DEX_ACTIVE` + `onApkOrDexPage()`：Dex/APK 页面一律返回原生门值，其余页面照常解锁 VIP。

### 版本自适应
- `DexScan` 直接解析 APK 的 `classes*.dex`，枚举 3 万多个类名；按「native 方法签名指纹」（native≥8 且 Z≥4 且 J≥2 且 String≥2）找门类，不再写死混淆类名。
- 「已安装应用」页按页面文本判定（已安装应用 + 用户应用/系统应用），并在该页强制门值回原生，实测 MT 原生列表可用。

### 配置（/sdcard/MT2/mtvip.conf）
- `injectList=off`：不注入已安装应用页
- `injectPlugin=off`：不注入插件页
- `dex=off`：关掉 Dex/APK 页回原生门值（默认开）
- `gate=stock`：调试用，全部门回原生值（等效临时关 VIP）

### 工程
- `build.sh` 加 `set -e`，修掉「javac 失败但继续用旧 classes 打包」的静默失败。
- 验收脚本重写为 14 项（含模块日志断言），清数据后单跑即 ALL GREEN。

## 1.1.0
- 插件中心本地化 + 「原版」20 秒联网旁路。
- 去除对 PC 的依赖（本地 hub / adb reverse / iptables 全部移除）。

## 1.0.0
- VIP 门方法 hook（11 个）、已安装应用页注入、资源守卫、启动自愈。