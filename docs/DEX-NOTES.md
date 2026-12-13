# DEX / 门类探测笔记（从 90+ 个一次性探针里提炼）

这份笔记记录当初是怎么摸清 MT 的自保护结构、怎么找到「门类」（会员判断所在类）的。探针脚本本体在 `scripts/archive/`（本地保留，不入库）。

## 1. MT 的自保护结构

- `bin.mt.plus` 的 dex 是加密的（私有格式），普通反编译拿不到可读字节码；
- 能在运行时拿到的是 `LoadPackageParam.appInfo.sourceDir` 指向的 `base.apk`，但里面的 `classes*.dex` 版本标记与常规 dex 不同；
- 因此策略不是「改 MT 的代码」，而是**运行时按方法签名特征找类，再改返回值**。

## 2. 找门类的算法（最终形态）

```
DexScan.classNames(apk)                   // 自己解析 string_ids / type_ids / class_defs
  → 32,621 个类名（实测值）
  → 过滤：类名长度 ≤ 40、含 '.'、简单名含非 ASCII 字符（混淆类名几乎都是这类）
  → Class.forName(name, false, cl) 只加载不初始化
  → 统计 native 方法：总数 / Z(boolean) / J(long) / S(String) / V(void)
  → 四层阈值，逐层放宽，一旦有候选就停：
        {natives≥8, Z≥4, J≥2, S≥2}   ← 实测本机命中这层
        {natives≥6, Z≥3, J≥1, S≥1}
        {natives≥4, Z≥2, J≥1, S≥1}
        {natives≥2, Z≥2, J≥0, S≥1}
  → 按 score = Z + 2J + 3S 排序（String 权重最高，因为它决定账号/会员名）
  → 逐个候选试挂，挂上 ≥5 个方法就采纳；全失败才回退写死类名
```

实测命中：`l.᩸᩻֡`（12 个 native：6×Z、3×J、2×S、1×V），挂上 11 个。

## 3. 验证信号（每次改动都看这三行）

```
gate scan level 0                     ← 第几层阈值命中
gate candidate l.᩸᩻֡ hooks=11 matched=true
gate selfcheck: Z=24 J=2 S=3 total=29  ← 30 秒后真被业务调用
```

如果 `hooks=` 有值但 `total=0`，说明挂上了但业务没走这条路（假阳性），去看 `gate … from <调用栈>`。

## 4. 在 MT 里打开 dex 的正确姿势（踩过的坑）

**坑 1：坐标点不动选择器**
打开 `classes.dex` 会弹「打开方式」，弹窗里的按钮 `input tap` 点不动（系统 chooser 不走同一套触摸注入），但**方向键 + 回车可以**：

```bash
input keyevent 20    # DPAD_DOWN 选中目标项
input keyevent 66    # ENTER 确认
```

**坑 2：`am start` 带非 ASCII 类名会失败**
`am start -n bin.mt.plus/l.ۜܶۜ` 会被 adb 的字符处理弄坏（`ActivityNotFoundException`），只能走 `-a VIEW -d file://… -t application/vnd.android.package-archive` 让 MT 自己去解析。

**坑 3：自己 d8 出来的 dex 被 MT 拒绝**
用 build-tools 37 编出来的 dex 头是 `dex\n039`，MT 解析器直接报 `bad magic value: 64 65 78 0a 30 33 39 00`。要测 dex 相关功能，得用真实 APK（dex 035/038）。

**坑 4：`uiautomator dump` 只看得到可见节点**
横向滚动工具栏时，屏外按钮抓不到——不是不存在。脚本里要么先 `input swipe` 再 dump，要么用 `adb shell input` 直接按坐标。

**坑 5：ADB 输入不了非 ASCII**
`input text` 只能输 ASCII；测中文搜索得用 uiautomator 的 `setText` 或直接改 uiautomator2 接口。

## 5. 结论

- 门类不靠名字、靠**方法签名形状**，所以 MT 改版本改名照样能找到；
- 加了四层阈值 + 多候选试挂后，即使新版把方法数削减，也能落到正确类上；
- 每一步都留了日志特征，换版本时看三行日志即可判断是「没找到」「挂不上」还是「挂上但没生效」。