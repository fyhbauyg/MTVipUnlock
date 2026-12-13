# MT VIP Unlock（mtvip）—— 已归档：这是一个失败的作品

> **结论先说：这个项目没有达成目标。**
>
> 想做的事是让 MT 管理器（`bin.mt.plus` 2.26.12 / 26120347）的**会员功能真正可用**。
> 实际做到的只是**界面层面显示会员**（侧栏显示「永久会员」、会员横幅消失、部分原本弹「需要开通会员」的入口不再弹）。
> **「反编译成 Java」这类真正有用的会员功能依然不可用**：点下去要么没反应，要么弹「该功能需要开通会员」。
> 折腾了 1.0.0 → 1.34.0 三十多个版本，最终没能突破它的服务端校验，因此归档，留作记录。

## 一、为什么判定失败（关键证据）

1. **门类 hook 只能改本地判断。** 通过 dex 指纹扫描定位到门类 `l.᩸᩻֡`（12 个 native、Z=6 J=3 S=2），改写 11 个方法后，`gate selfcheck: Z=147 J=38 S=7 total=192`，界面确实变成了会员。
2. **「反编译」不走这些门方法。** 用户实测点「反编译」时，日志里只有 `MTVIP: dialog: l.᩻ۛ`（会员提示弹窗），**没有任何 `gate … from …` 调用**，说明这个功能读的是别处的状态。
3. **MT 的会员判定有服务端成分。** 把本地状态改成会员后，反编译要么静默失败、要么提示需要会员；插件下载则直接 `java.io.IOException: Download failed`（MT 自己的下载线程 `l.֫ᩴ᩶.ۛ` 抛出）。
4. **没有找到可行的绕过点。** 后续尝试（页面识别回原生、按调用栈区分返回值、类名 ASCII 启发式）都只在「弹提示 / 不弹提示」之间来回，没有让功能真正跑起来。

## 二、实际可用的部分（作为记录保留）

| 能力 | 状态 |
|---|---|
| 侧栏显示「永久会员」+ 注册时间、无会员横幅 | 可用 |
| 门类版本自适应定位（不写死类名，按方法指纹扫描） | 可用（`gate scan level 0` → 候选 → hooks=11） |
| 「已安装应用」页自建列表（搜索/排序/详情复制/路径跳转/卸载/冻结） | 可用，但默认关闭（`injectList=on` 才注入） |
| 独立日志页（LSPosed 右下角 ▶ 进入，按需拉取、SAF 导出） | 可用 |
| 插件管理页本地插件中心 | 已废弃（MT 插件依赖服务器 VIP，自建页无意义） |
| **反编译成 Java** | **不可用（本项目失败点）** |
| **插件下载安装** | **不可用（MT 侧 Download failed）** |

## 三、目录结构

```
mtvip/
  module/
    AndroidManifest.xml        legacy xposed 元数据 + xposedscope(推荐作用域 bin.mt.plus) + LogActivity
    java/com/yg/mtvip/
      MTVipModule.java         门类 hook、页面注入、内存环形日志、按需 dump、自愈
      DexScan.java             dex 解析找门类（string_ids/type_ids/class_defs）
      YgList.java              自建「已安装应用」页（默认不注入）
      PluginLocal.java         历史遗留的本地插件中心（默认不注入）
      LogActivity.java         独立日志页：拉取 / 复制 / 导出到自选位置
    build.sh                   aapt2 → javac → d8 → zip → zipalign → apksigner
  scripts/                     部署、验收、诊断、发版脚本（含 archive/ 历史探针）
  docs/                        EVIDENCE.md（版本时间线）/ SOLUTION.md / DEX-NOTES.md
```

## 四、安装（如果仍想试）

1. 装 LSPosed（Zygisk 版）并重启；
2. 安装 `MTVipUnlock-<版本>.apk`；
3. LSPosed → 模块 → 启用「MT VIP Unlock」，作用域**只勾 `bin.mt.plus`**；
4. 强制停止 MT 管理器再打开。

进 LSPosed 模块页点右下角 ▶ 可打开日志页：先点「拉取日志」（需要「所有文件访问权限」），再用「导出日志文件…」保存到自选位置。

## 五、配置

`/sdcard/MT2/mtvip.conf`（按需，一行一个）：

```
injectList=on       # 注入自建「已安装应用」列表（默认关，用 MT 原生列表）
injectPlugin=on     # 注入本地插件中心（默认关）
ascii=off           # 类信息/反编译页不按 Dex 页处理（默认 on）
gate=stock          # 门值全部回原生（排查用）
updateRepo=owner/repo
```

## 六、验证与数据

- `scripts/verify_all.sh`：14 项验收；`scripts/features_test.sh`：10 项功能抽查；
- `scripts/accept.sh`：两者合并跑，输出 `TOTAL: pass=N fail=M`；
- 历史版本线见 `CHANGELOG.md`，取证过程见 `docs/EVIDENCE.md`（含 1.0.0 → 1.34.0 时间线）。

## 七、已知限制

- 只对 `bin.mt.plus` 2.26.12 实测；门类靠方法指纹猜测，换版本可能失配；
- 不写 `/sdcard` 日志文件：模块只在内存留最近 900 行，用户点「拉取日志」时才落一次 `dump.log`；
- 「反编译」「插件下载」依赖 MT 服务端校验，本项目**没有**打通，也不打算继续尝试。

## 八、许可证

MIT（见 `LICENSE`）。

---

写这个 README 的时候，作者已经确认：**方向对了，但打不穿。** 留档在此，供后来者少走这几步弯路。