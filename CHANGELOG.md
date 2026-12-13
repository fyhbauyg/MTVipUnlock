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
## 项目结论（1.34.0 起归档）

- **未达成目标**：会员界面可用，但「反编译成 Java」「插件下载」等依赖 MT 服务端校验的功能仍不可用。
- 决定性证据：点「反编译」时日志只有 `dialog: l.᩻ۛ`，无任何 `gate … from …` 调用 → 该功能不走已 hook 的门类；插件下载失败发生在 MT 自己的下载线程（`l.֫ᩴ᩶.ۛ` → Download failed）。
- 保留可用能力：会员界面显示、门类版本自适应定位、自建应用列表（默认关）、独立日志页（按需拉取 + SAF 导出）。
- 详见 README「为什么判定失败」。

## 1.34.0（当前）

- 「拉取日志」加了前置检查与失败说明：没授权就直接跳授权页并提示；3 秒后仍没取到会列出三条排查项（授权 / MT 是否在运行 / 模块是否启用），不再只显示一句英文异常。
- 实测端到端：点「拉取日志」后正文出现 `loading into bin.mt.plus pid=…`、`dex classes scanned: 32621` 等真实日志。
- 版本号 1.34.0 / versionCode 440。

## 1.33.0

- 修「拉取日志」取不到：模块侧改成后台每 2 秒看一次标记文件，日志页点一下就完成取日志，**不需要切回 MT**。
- 实测：冷启动 MT 后 `/sdcard/MTVip` 不存在（不自动建文件）；放标记 4 秒后出现 dump.log（27 行）。
- 版本号 1.33.0 / versionCode 430。

## 1.32.0

- **彻底不再自动写日志文件**：模块平时只在内存留最近 900 行（环形缓冲），`/sdcard/` 下不创建任何日志。
- 日志页改为「按需拉取」：点「拉取日志」→ 写一个一次性标记 → MT 下次回到前台时把内存日志导到 `/sdcard/MTVip/dump.log`（覆盖写）→ 页面读取显示，可用「导出日志文件…」走系统保存对话框另存。
- 验证：冷启动 MT 后 `/sdcard/MTVip` 不存在；点一次拉取才出现 dump.log（实测 28 行），标记自动删除。
- 版本号 1.32.0 / versionCode 420。

## 1.31.0

- 恢复模块自带日志文件，但改写到**模块自己的目录** `/sdcard/MTVip/mtvip.log`（不再往 MT 的 /sdcard/MT2 里塞），512KB 轮转；conf 写 `filelog=off` 可关闭。
- 日志页改读新路径（自动回退到旧的 /sdcard/MT2/mtvip.log），「导出日志文件…」仍走系统保存对话框。
- 新增 conf `ascii=off`：关掉后「类信息/反编译」页按会员处理（默认开＝回原生）。方便对比两种行为。
- 版本号 1.31.0 / versionCode 410。

## 1.30.0

- **不再生成 `/sdcard/MT2/mtvip.log`**：模块日志只写 LSPosed 日志（标签 MTVip），按你的要求删掉了自动落文件的逻辑。
- 日志页相应调整：文件不存在时提示去 LSPosed → 日志 查看。
- 版本号 1.30.0 / versionCode 400。

## 1.29.0

- 日志页布局重做：标题显示版本号（vX.Y.Z），按钮拆成两行固定显示——第一行 刷新/复制全部/去授权，第二行「导出日志文件…」（走系统保存对话框）。之前按钮行可能被挤出屏幕。
- 版本号 1.29.0 / versionCode 390。

## 1.28.0

- 独立日志页：进入时若没有「所有文件访问权限」，会 Toast 提示并**自动跳到系统授权页**（不用自己找）。
- 日志页按钮行改为可横滑，窄屏也点得到「导出到…」。
- 门值在「类信息 / 反编译」这类**标题是类名（纯 ASCII）**的页面也回原生，避免点了没反应。
- 版本号 1.28.0 / versionCode 380。

## 1.27.0

- 新增**独立日志页面** `LogActivity`（LSPosed 模块页右下角「启动」进入，和 Scene 一样）：预览最近 300 行、复制全部、「导出到…」走系统保存对话框选位置。
- 页面内置「去授权」：跳系统「所有文件访问权限」；未授权时正文提示怎么开，不用 root。
- 已安装应用页**默认不注入**（用 MT 原生列表，你实测原生列表正常）；需要自建列表时 conf 写 `injectList=on`。
- 插件页仍默认不注入。
- 版本号 1.27.0 / versionCode 370。

## 1.26.0

- 「原版」按钮改用时间窗（5 分钟）而不是一次性标志：点了之后不再被立刻重新注入。
- 插件页默认**不再注入**（MT 的插件依赖服务器 VIP，自建本地页意义不大）；需要时 conf 写 `injectPlugin=on`。
- 新增 LogPanel：计划在 MT 设置页挂「日志」悬浮入口（当前版本钩子未命中，见下轮）。
- 版本号 1.26.0 / versionCode 360。

## 1.25.0

- 应用列表新增「原版」按钮：点一下本次不注入，MT 自己重建页面显示原生列表（对应你之前要的「切换到原版已安装应用列表」入口）。
- 「卸载 / 冻结」从工具栏移进详情弹窗（信息页），工具栏只留 搜索 / 用户 / 系统 / 全部 / 排序 / 原版。
- 详情弹窗新增可跳转的路径行：APK 路径（跳所在目录）、数据目录 `/data/data/<pkg>`、外部数据 `/sdcard/Android/data/<pkg>`；打不开目录就复制路径。
- 插件页「原版」旁路期间，门值同时回原生（20s → 120s）：让 MT 自己的插件下载/校验走真实分支，修「插件安装不了 / Download failed」。
- 版本号 1.25.0 / versionCode 350。

## 1.24.0

- 详情弹窗改成「每行可点」（你选的 A1）：APK 路径 / 包名 / 版本 / 大小 / 类型 / UID 各占一行，点一下复制；点 APK 路径先尝试用 MT 打开所在目录，打不开则退回复制。
- 版本号 1.24.0 / versionCode 340。

## 1.23.0

- LSPosed 作用域声明「推荐应用」：manifest 增加 `xposedscope`（`bin.mt.plus`），模块详情页会标出推荐勾选项，不用猜勾谁。
- 应用列表**渐进加载**：每 25 个包刷一次界面，图标改到第二遍分批补，实测打开列表约 1 秒就填满（310 个应用），不再长时间白屏「正在枚举应用…」。
- `build.sh` 的 aapt2 link 改为自动收集 `build/res/*.flat`（之前写死只链 strings，新增资源会链不上）。
- 版本号 1.23.0 / versionCode 330。

## 1.22.0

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