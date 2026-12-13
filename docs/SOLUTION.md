# MT 2.26.12 「服务器校验」处置总览

目标：把依赖服务端判定的 MT 功能，改成不依赖服务器也能用；改不了的就整页换掉。

## 一、结论表

| 功能 | 原来 | 现在 | 依据 |
|---|---|---|---|
| VIP / 永久会员 / 到期 | 服务端判定 | 本地门方法改写（11 个 native） | 断网 8/8 全绿 |
| 账号面板 / 用户信息 | 服务端资料，且会崩 | 合成账号 + 资源守卫，不崩且显示永久会员 | pid 不变、显示注册时间 |
| 已安装应用列表 | VIP 态必空（读 <files>/data 失败） | 注入自建 YG 列表（搜索/筛选/启动/详情） | 68 行 |
| 插件中心（目录） | 纯服务器目录 | 注入本地页：扫描 + 包信息解析 + 搜索/排序 + root 安装 | 10 个 APK、点装可替换包 |
| 云盘内容 / 卡密核销 / 账号绑定 | 需要服务端数据本体 | 进程内改响应无效（已证），只能逐页换屏 | 见 §四 |

## 二、为什么不能靠改 HTTP 响应

NetSpy 在 MT 进程里挂了四条线（都确认装上）：

- `com.android.okhttp.internal.huc.HttpURLConnectionImpl/DelegatingHttpsURLConnection.getInputStream`（含响应体捕获与回填）
- `org.apache.http.impl.client.AbstractHttpClient/DefaultHttpClient.execute`
- `android.webkit.WebView.loadUrl`
- `okhttp3.OkHttpClient.newCall` / `RealInterceptorChain.proceed`（类不存在则跳过）

对照组能抓到 Umeng 的完整请求体（URL + 200 + JSON），但「插件中心」加载真实目录时**四条线全无记录**。
说明 MT 自家 API 不走这些 Java HTTP 栈（独立进程 / 原生实现 / 本地缓存），进程内改响应这条路不成立。

## 三、注入换屏的机制（复用同一套）

```java
// Activity.onCreate / onResume after → decorView.postDelayed(400ms)
if (class == APPACT_CLASS "l.\u1a77\u1a78\u1a76")  → setContentView(YgList.build(a));      // 已安装应用
else if (containsText(decor, "插件管理"))           → setContentView(PluginLocal.build(a)); // 插件中心
```

要点：
1. 只在 onCreate 里 setContentView 无效——那一刻还在 MT 自己的 onCreate 内，随后会被覆盖；
2. 用页面文本判定比硬编码混淆类名可靠（`l.ۚ۫᩶` 的码点在日志里出现过但常量匹配不上）；
3. postDelayed 400ms 再替换才稳定生效。

## 四、已知边界

- 只对 `bin.mt.plus 2.26.12 (26120347)` 有效；换版本要重新定位门类与缓存读取器。
- 需要服务端**数据本体**的功能（云盘文件、卡密核销结果、账号绑定状态）无法凭空造出，只能换屏。
- root 安装走 `cp → /data/local/tmp → pm install`，直接吃 /sdcard 会被 SELinux 拦（`avc: denied read ... fuse`）。
- 给 MT 自己换包会杀掉 MT 当前进程（正常现象），重装后模块照常注入（verify_all 复验过）。

## 五、验收与回退

```bash
bash mtvip/scripts/verify_all.sh        # 14 项验收，期望 pass=14 fail=0（ALL GREEN）
bash mtvip/scripts/quick_deploy.sh      # 装模块 + 打开插件页 + 截图（不重启）
bash mtvip/scripts/deploy.sh            # 装模块 + 重启 + 验收
```

回退：

```bash
adb shell su -c 'sh /data/adb/modules/zygisk_lsposed/lspctl module disable com.yg.mtvip --user 0'
adb shell su -c reboot
```

## 五之零、反编译（Dex编辑器++）结论（v1.2）

**MT 的 Java 反编译不是服务器门禁，本地就能跑**（APK 内置 jadx）。此前「一点就报错」有两个原因，都已解决：

1. **我们自己的 VIP 值把 MT 带进了异常分支**：Dex/APK 页面一律回原生门值（`DEX_ACTIVE` + `onApkOrDexPage()` + 类名兜底 `l.ۜܶۜ`）；
2. **测试样本的 dex 版本太新**：模块自己用 d8 打出来的是 `dex\n039`，MT 的 dex 解析器不认，报 `bad magic value: 64 65 78 0a 30 33 39 00`。换真实 APK（dex 035/038）即可。

实测（VIP 开启状态）：

```
打开 MT 自己的 base.apk → 查看 → classes.dex → 选择器[Dex编辑器++] → 全选/确定
→ Dex编辑器++｜临时工程｜浏览｜最近｜搜索｜常量｜android.media｜androidx｜bin.mt｜com｜java｜l｜
模块日志：MTVIP: dex page: true (Dex编辑器)
```

## 五之一、版本自适应（v1.1）

模块不再依赖任何混淆类名，三道自适应：

1. **门类发现**：`DexScan` 自己解析 APK 的 `classes*.dex`（string_ids / type_ids / class_defs），拿到全部类名；
   对「非 ASCII 短类名」逐个 `Class.forName(name,false,cl)`，按方法签名指纹打分：
   `native>=8 && boolean>=4 && long>=2 && String>=2` → 候选门类（本机实测 12 个 native：6×Z/3×J/2×S/1×V）。
2. **页面判定**：不认类名，按页面文本判定——「已安装应用 + 用户应用/系统应用」→ 列表页；「插件管理」→ 插件页。
3. **列表页门值覆盖**：`APP_LIST_ACTIVE` 为真时门方法一律返回原生值（该页不需要 VIP）。
   验证方式：`/sdcard/MT2/mtvip.conf` 写 `injectList=off` 关掉注入，MT 自己渲染列表仍有真实条目（已实测）。

## 五之二、配置开关

    /sdcard/MT2/mtvip.conf
      injectList=off      # 不注入「已安装应用」页，用 MT 原生列表
      injectPlugin=off    # 不注入插件页，用 MT 原生插件页
      dex=off             # 关掉「Dex/APK 页回原生门值」（默认开，关掉后 Dex编辑器++ 会报错）
      gate=stock          # 调试用：全部门回原生值（等效临时关闭 VIP）

模块每次页面 resume 读一次（mtime 缓存），日志打印 `MTVIP: conf: injectList=… injectPlugin=…`。

## 五之四、最终形态（v1.0 定稿）

- 模块**不依赖电脑**：没有本地服务器、没有 adb reverse、没有 iptables 规则；装上即可用。
- 网络接管（hub.mt.cc + 自签证书 + DNAT）作为**实验分支**保留在 `mtvip/localhub/` 与 `docs/EVIDENCE.md §11.8`，默认不启用；
  若将来要伪造登录态再启用（命令见 §11.8）。
- 插件页策略：默认注入本地页（离线）；点顶栏「原版」→ 20 秒内不注入 → 显示 MT 自己的插件页，此时 MT 按系统网络正常联网下载。
- 因此「平时不联网、下插件才联网」由**页面切换**实现，不靠网络层拦截。

## 五之三、后续增量（v1.3 – v1.16）

自 1.2.0 之后，模块在**不改动门值策略**的前提下不断加厚两个注入页面与可观测性：

| 版本 | 增量 | 关键实现 |
| --- | --- | --- |
| 1.3.0 | 插件页「全装」 | 拷到 /data/local/tmp 再 `pm install -r`（直接装 /sdcard 会被 SELinux 拒） |
| 1.4.0 | 已安装应用页「卸载」多选 | 选择模式 + 逐个 `pm uninstall` + Toast 汇总 |
| 1.5.0 | 插件页「导出」CSV | 手写 `csv()` 转义，写 /sdcard/MT2/plugins.csv |
| 1.6.0 | 插件页「设置」面板 | 页内展开四个开关，改 conf 立即落盘（避开注入视图弹 Dialog 渲染不出的坑） |
| 1.7.0 | 「可更新」过滤 | 本地 versionCode(meta 的 `ver (code)`) 对比 `getLongVersionCode()` |
| 1.8.0 | 列表页排序 | 名称/大小/版本三态，作用在筛选后的结果上 |
| 1.9.0 | 搜索高亮 | `SpannableString` + `ForegroundColorSpan(0xFFFFD54F)`，命中即标黄 |
| 1.10.0 | 分类过滤 | 文件名+标签关键词归类（去广告/签名/汉化/工具/其他） |
| 1.11.0 | 列表页「冻结」 | `pm disable-user --user 0` / `pm enable`，前查 `pm list packages -d` |
| 1.12.0 | CSV 增 frozen 列 | 一次性读 `pm list packages -d` 建集合后标注 |
| 1.13.0 | 分类分组标题 | 数据换成 `List<Object>`（String=标题 / File=条目），Adapter 按类型分支 |
| 1.14.0 | 日志落盘 | `log()` 同时写 /sdcard/MT2/mtvip.log，512KB 轮转为 .1 |
| 1.15.0 | 日志按钮 + 检查更新 | 导出到 Download / 长按复制 20 行；`updateRepo` + GitHub releases API，只提示不自动装 |
| 1.16.0 | 更新检查日志 | 结果打一条 `update check(<repo>) -> …`，实测按钮变「去下载」 |

两条工程约束（都是踩过坑才加的）：

1. `build.sh` 必须 `set -e`：早期 javac 报错后仍产出旧 classes，导致多轮改动看似生效实则没打进去。
2. 注入页工具栏用 `HorizontalScrollView` 包一层：按钮一多就会把标题和末尾按钮挤出屏幕（`uiautomator` 抓不到＝用户也点不到）。

## 六、产物清单

    mtvip/module/java/com/yg/mtvip/MTVipModule.java   门改写 + GUARD + 资源守卫 + 注入调度 + NetSpy 接线
    mtvip/module/java/com/yg/mtvip/YgList.java        已安装应用页（搜索/筛选/启动/详情）
    mtvip/module/java/com/yg/mtvip/PluginLocal.java   插件中心本地页（扫描/包信息/搜索/排序/root 安装）
    mtvip/module/java/com/yg/mtvip/NetSpy.java        HTTP/WebView/okhttp 观测（含响应体捕获）
    mtvip/scripts/*.sh                                构建、部署、验收、专项测试脚本
    mtvip/docs/EVIDENCE.md                            全过程证据（第 11 节为本线结论）