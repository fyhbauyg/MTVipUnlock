package com.yg.mtvip;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * MT Manager (bin.mt.plus) VIP unlock - legacy Xposed API (assets/xposed_init).
 *
 * VIP host class: l.\u1a78\u1a7b\u05a1 with 6x()Z + 3x()J + 2xString + 1x()V native methods.
 * App-list cache reader: l.\u06ec\u1a78\u1a76.\u06db() - on the VIP path it opens
 *   files/data and throws IOException, killing the whole "installed apps" pipeline.
 *   While that method runs we let the VIP gate report the stock value (GUARD),
 *   so the stock code path is taken and the list still loads.
 */
public final class MTVipModule implements IXposedHookLoadPackage {

    private static final String TAG = "MTVIP";

    private static final String PKG_MAIN = "bin.mt.plus";
    private static final String PKG_CANARY = "bin.mt.plus.canary";

    private static final String VIP_CLASS =
            "l." + (char) 0x1a78 + (char) 0x1a7b + (char) 0x05a1;
    private static final String APPCACHE_CLASS =
            "l." + (char) 0x06ec + (char) 0x1a78 + (char) 0x1a76;
    /** MT's "installed apps" activity, confirmed from the live window: bin.mt.plus/l.᩷᩸᩶ */
    private static final String APPACT_CLASS =
            "l." + (char) 0x1a77 + (char) 0x1a78 + (char) 0x1a76;
    /** MT's plugin manager activity (holds the server-driven "插件中心" tab). */
    private static final String PLUGINACT_CLASS =
            "l." + (char) 0x8e65 + (char) 0x90e2 + (char) 0x5c8d + (char) 0x79e8;
    private static final String APPCACHE_METHOD = String.valueOf((char) 0x06db);

    private static final long FAR_FUTURE = 2100L * 365 * 24 * 3600 * 1000;
    private static final String ACCOUNT_TEXT = "love00179310";
    private static final String VIP_TEXT = "VIP";

    /** MT data-layer classes captured from live stacks; they must keep seeing the stock gate values. */
    private static final java.util.Set<String> DATA_LAYER = new java.util.HashSet<String>(java.util.Arrays.asList(
            "l.__none__"));

    /** class + method pairs that must keep the stock gate values (list builders) */
    private static final java.util.Set<String> DATA_LAYER_METHODS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "l.__none__#__none__"));

    private static boolean viaDataLayer() {
        try {
            StackTraceElement[] st = Thread.currentThread().getStackTrace();
            for (int i = 0; i < st.length && i < 18; i++) {
                if (DATA_LAYER.contains(st[i].getClassName())) {
                    return true;
                }
                if (DATA_LAYER_METHODS.contains(st[i].getClassName() + "#" + st[i].getMethodName())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isMainThread() {
        try {
            return android.os.Looper.getMainLooper().getThread() == Thread.currentThread();
        } catch (Throwable t) {
            return true;
        }
    }

    /** 只在内存里留一圈日志，用户点「导出」时才落一次盘，平时不创建任何文件 */
    public static final String ACTION_DUMP = "com.yg.mtvip.DUMP_LOG";
    /** 日志页放这个标记文件 → MT 进程下次 onResume 时把内存日志 dump 出来（用户点一次才发生） */
    public static final String PULL_MARK = "/sdcard/MTVip/.pull";
    public static final String DUMP_FILE = "/sdcard/MTVip/dump.log";
    private static final java.util.ArrayDeque<String> RING = new java.util.ArrayDeque<String>();
    private static final int RING_MAX = 900;
    private static final long LOG_MAX = 512 * 1024L;

    /** 只在用户点「导出」时把内存缓冲写到 /sdcard/MTVip/dump.log（每次覆盖） */
    public static void dumpRing() {
        try {
            java.io.File f = new java.io.File(DUMP_FILE);
            java.io.File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            java.io.FileWriter w = new java.io.FileWriter(f, false);
            synchronized (RING) {
                for (String l : RING) w.write(l + "\n");
            }
            w.close();
            XposedBridge.log(TAG + ": dumped " + RING.size() + " lines -> " + DUMP_FILE);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": dump failed " + t);
        }
    }

    /** 后台每 2 秒看一眼标记文件：日志页点了「拉取」就把内存日志 dump 出来（无需切回 MT） */
    private static void startPullWatcher() {
        try {
            Thread t = new Thread(new Runnable() {
                public void run() {
                    while (true) {
                        try {
                            Thread.sleep(2000L);
                            java.io.File mark = new java.io.File(PULL_MARK);
                            if (mark.exists()) {
                                mark.delete();
                                dumpRing();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }, "yg-log-pull");
            t.setDaemon(true);
            t.start();
        } catch (Throwable ignored) {
        }
    }

    /** 在 MT 进程里注册「导出日志」广播，日志页发广播即可取到缓冲 */
    private static void registerDumpReceiver() {
        try {
            final android.app.Application app = android.app.AndroidAppHelper.currentApplication();
            if (app == null) return;
            android.content.IntentFilter f = new android.content.IntentFilter(ACTION_DUMP);
            app.registerReceiver(new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context c, android.content.Intent i) {
                    dumpRing();
                }
            }, f);
            log("dump receiver registered");
        } catch (Throwable t) {
            log("dump receiver failed: " + t);
        }
    }

    private static void log(String s) {
        XposedBridge.log(TAG + ": " + s);
        // 平时不落盘：只留内存环形缓冲，用户点导出时才 dump 一次
        try {
            String line = new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS").format(new java.util.Date())
                    + " [" + android.os.Process.myPid() + "] " + s;
            synchronized (RING) {
                RING.addLast(line);
                while (RING.size() > RING_MAX) RING.removeFirst();
            }
        } catch (Throwable ignored) {
        }

    }

    /** 门方法被真实调用的次数（按返回类型分开），用于判断 hook 是否真的生效 */
    /** 按方法名统计的调用次数，selfcheck 时按次数倒序列出 */
    private static final java.util.Map<String, java.util.concurrent.atomic.AtomicInteger> HITS =
            new java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>();

    private static void hit(String name) {
        java.util.concurrent.atomic.AtomicInteger c = HITS.get(name);
        if (c == null) {
            c = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicInteger prev = HITS.putIfAbsent(name, c);
            if (prev != null) c = prev;
        }
        c.incrementAndGet();
    }

    private static final java.util.concurrent.atomic.AtomicInteger HIT_Z = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger HIT_J = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger HIT_S = new java.util.concurrent.atomic.AtomicInteger();

    private static void scheduleSelfCheck() {
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    int z = HIT_Z.get(), j = HIT_J.get(), s = HIT_S.get();
                    int total = z + j + s;
                    log("gate selfcheck: Z=" + z + " J=" + j + " S=" + s + " total=" + total
                            + (total > 0 ? " (门方法已被业务调用，hook 生效)" : " (30 秒内无人调用，可能没生效)"));
                    try {
                        java.util.List<java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger>> list =
                                new java.util.ArrayList<java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger>>(HITS.entrySet());
                        java.util.Collections.sort(list, new java.util.Comparator<java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger>>() {
                            public int compare(java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger> a,
                                              java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger> b) {
                                return Integer.compare(b.getValue().get(), a.getValue().get());
                            }
                        });
                        StringBuilder sb = new StringBuilder();
                        int shown = 0;
                        for (java.util.Map.Entry<String, java.util.concurrent.atomic.AtomicInteger> en : list) {
                            if (shown++ >= 8) break;
                            if (sb.length() > 0) sb.append(", ");
                            sb.append(en.getKey()).append('=').append(en.getValue().get());
                        }
                        log("gate selfcheck detail: " + (sb.length() == 0 ? "(none)" : sb.toString()));
                    } catch (Throwable ignored) {
                    }
                }
            }, 30000L);
        } catch (Throwable t) {
            log("gate selfcheck schedule failed: " + t);
        }
    }

    private static final ThreadLocal<Integer> CALLS = new ThreadLocal<Integer>() {
        @Override
        protected Integer initialValue() {
            return 0;
        }
    };

    /** 「已安装应用」页处于前台时为 true：该页上不需要 VIP，门一律给原生值，列表就不会走 VIP 专用缓存 */
    private static volatile boolean APP_LIST_ACTIVE = false;

    /** 错误弹窗 Activity（jadx: l.ۙᩳۢ）——仅用于诊断日志 */
    private static final String ERRACT_CLASS = "l." + (char) 0x06D9 + (char) 0x1A73 + (char) 0x06E2;

    /** Dex 编辑器 Activity（jadx: l.ActivityC6963 = l.ۜܶۜ） */
    private static final String DEXACT_CLASS = "l." + (char) 0x06DC + (char) 0x0736 + (char) 0x06DC;

    /** 配置文件 /sdcard/MT2/mtvip.conf：injectList=off / injectPlugin=off 可关掉对应页面的注入 */
    private static volatile long CONF_MTIME = -1L;
    /** 已安装应用页默认不注入（用 MT 原生列表）；需要时 conf 写 injectList=on */
    /** 是否写 /sdcard/MTVip/mtvip.log（默认开；conf 写 filelog=off 可关） */
    private static volatile boolean CONF_FILE_LOG = true;
    /** 类信息/反编译页是否按 Dex 页处理（默认开；conf 写 ascii=off 可关，关掉后这些页面按会员处理） */
    private static volatile boolean CONF_ASCII_DEX = true;
    private static volatile boolean CONF_INJECT_LIST = false;
    /** 插件页默认不注入：MT 的插件依赖服务器 VIP，自建本地页意义不大；需要时 conf 写 injectPlugin=on */
    private static volatile boolean CONF_INJECT_PLUGIN = false;
    /** 实验开关：gate=stock 时所有门一律返回原生值（用于对照实验） */
    private static volatile boolean CONF_GATE_STOCK = false;
    /** dex=off 可关掉「Dex/APK 页回原生值」（默认开） */
    private static volatile boolean CONF_DEX_STOCK = true;

    /** Dex/APK 相关页面：这些页上 VIP 值会用坏 MT 的内部状态（实测：VIP 开 → Dex编辑器++ 报错），一律回原生值 */
    private static volatile boolean DEX_ACTIVE = false;

    /** 取当前前台 Activity 的标题（门调用时实时判断用） */
    private static String topTitle() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object cur = at.getMethod("currentActivityThread").invoke(null);
            java.lang.reflect.Field f = at.getDeclaredField("mActivities");
            f.setAccessible(true);
            Object map = f.get(cur);
            if (!(map instanceof java.util.Map)) return "";
            for (Object rec : ((java.util.Map<?, ?>) map).values()) {
                java.lang.reflect.Field pf = rec.getClass().getDeclaredField("paused");
                pf.setAccessible(true);
                if (Boolean.TRUE.equals(pf.get(rec))) continue;
                java.lang.reflect.Field actF = rec.getClass().getDeclaredField("activity");
                actF.setAccessible(true);
                Object aObj = actF.get(rec);
                if (!(aObj instanceof android.app.Activity)) continue;
                android.app.Activity a = (android.app.Activity) aObj;
                CharSequence t = a.getTitle();
                return t == null ? "" : t.toString();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static boolean onApkOrDexPage() {
        String ts = topTitle();
        if (ts.contains(".apk") || ts.contains("Dex") || ts.contains("classes.dex") || ts.contains("编辑")) {
            return true;
        }
        // 类信息 / 反编译等页面标题就是类名（纯 ASCII，如 MediaDrmThrowable）→ 也算 Dex 系页面
        if (ts.length() > 0) {
            boolean ascii = true;
            for (int i = 0; i < ts.length(); i++) {
                char c = ts.charAt(i);
                if (c > 0x7F) { ascii = false; break; }
            }
            if (CONF_ASCII_DEX && ascii && !ts.contains(" ")) return true;
        }
        // 标题拿不到时退化为类名判断：Dex 编辑器 Activity（jadx: l.ActivityC6963 = l.ۜܶۜ）
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object cur = at.getMethod("currentActivityThread").invoke(null);
            java.lang.reflect.Field f = at.getDeclaredField("mActivities");
            f.setAccessible(true);
            Object map = f.get(cur);
            if (map instanceof java.util.Map) {
                for (Object rec : ((java.util.Map<?, ?>) map).values()) {
                    java.lang.reflect.Field pf = rec.getClass().getDeclaredField("paused");
                    pf.setAccessible(true);
                    if ((Boolean) pf.get(rec)) continue;
                    java.lang.reflect.Field af = rec.getClass().getDeclaredField("activity");
                    af.setAccessible(true);
                    Object a = af.get(rec);
                    if (a == null) continue;
                    String cn = a.getClass().getName();
                    if (DEXACT_CLASS.equals(cn)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void reloadConf() {
        try {
            java.io.File f = new java.io.File("/sdcard/MT2/mtvip.conf");
            long m = f.exists() ? f.lastModified() : 0L;
            if (m == CONF_MTIME) return;
            CONF_MTIME = m;
            CONF_INJECT_LIST = false;
            CONF_INJECT_PLUGIN = false;
            if (m == 0L) return;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("injectList=")) CONF_INJECT_LIST = !line.endsWith("off");
                if (line.startsWith("injectPlugin=")) CONF_INJECT_PLUGIN = !line.endsWith("off");   // 显式 on 才注入
                if (line.startsWith("filelog=")) CONF_FILE_LOG = !line.endsWith("off");
                if (line.startsWith("ascii=")) CONF_ASCII_DEX = !line.endsWith("off");
                if (line.startsWith("gate=")) CONF_GATE_STOCK = line.endsWith("stock");
                if (line.startsWith("dex=")) CONF_DEX_STOCK = !line.endsWith("off");
            }
            r.close();
            log("conf: injectList=" + CONF_INJECT_LIST + " injectPlugin=" + CONF_INJECT_PLUGIN);
        } catch (Throwable ignored) {
        }
    }

    /** 运行时学到的“该走原生门值”的调用方类（读到 <files>/data 的那个类），版本无关 */
    private static volatile String LEARNED_GUARD_CLASS = null;

    /** 看当前调用栈里有没有那个类 */
    private static boolean inLearnedCaller() {
        String learned = LEARNED_GUARD_CLASS;
        if (learned == null) return false;
        try {
            StackTraceElement[] st = Thread.currentThread().getStackTrace();
            for (int i = 0; i < st.length && i < 24; i++) {
                if (learned.equals(st[i].getClassName())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 首次看到 MT 去开 <files>/data 时，把它的调用方类记下来 */
    private static void learnGuardCaller() {
        if (LEARNED_GUARD_CLASS != null) return;
        try {
            StackTraceElement[] st = Thread.currentThread().getStackTrace();
            for (int i = 0; i < st.length; i++) {
                String cn = st[i].getClassName();
                if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("com.yg.")
                        || cn.startsWith("de.robv.") || cn.startsWith("com.android.")) continue;
                LEARNED_GUARD_CLASS = cn;
                log("learned guard caller: " + cn);
                return;
            }
        } catch (Throwable ignored) {
        }
    }

    /** 诊断：任何 Dialog 显示时记录其类名，用于定位「错误信息」弹窗 */
    private static void hookDialogs(ClassLoader cl) {
        try {
            Class<?> dlg = Class.forName("android.app.Dialog", false, cl);
            XposedBridge.hookAllMethods(dlg, "show", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        log("dialog: " + p.thisObject.getClass().getName());
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            log("dialog hook failed: " + t);
        }
    }

    private static void hookDataFileOpen(ClassLoader cl) {
        try {
            Class<?> fis = Class.forName("java.io.FileInputStream", false, cl);
            XposedBridge.hookAllConstructors(fis, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        Object a0 = p.args.length > 0 ? p.args[0] : null;
                        String path = null;
                        if (a0 instanceof String) path = (String) a0;
                        else if (a0 instanceof java.io.File) path = ((java.io.File) a0).getAbsolutePath();
                        if (path != null && path.endsWith("/files/data")) learnGuardCaller();
                    } catch (Throwable ignored) {
                    }
                }
            });
            log("data-open learner installed");
        } catch (Throwable t) {
            log("data-open learner failed: " + t);
        }
    }

    private static final ThreadLocal<Boolean> GUARD = new ThreadLocal<Boolean>() {
        @Override
        protected Boolean initialValue() {
            return Boolean.FALSE;
        }
    };

    /** 是否命中已知版本的精确类名（否则走特征扫描得到的类，字符串门返回统一值） */
    private static volatile boolean VERSION_MATCHED = false;

    /** 从 dex 里按“native 方法签名模式”找出 VIP 门类，不依赖混淆名 */
    private static java.util.List<Class<?>> findGateCandidates(ClassLoader cl, String apk) {
        try {
            if (apk == null || apk.length() == 0) {
                log("gate discovery: no apk path");
                return new java.util.ArrayList<Class<?>>();
            }
            java.util.List<String> names = DexScan.classNames(apk);
            log("dex classes scanned: " + names.size());
            java.util.List<Integer> scores = new java.util.ArrayList<Integer>();
            java.util.List<Class<?>> found = new java.util.ArrayList<Class<?>>();
            int[][] levels = new int[][]{
                    {8, 4, 2, 2},
                    {6, 3, 1, 1},
                    {4, 2, 1, 1},
                    {2, 2, 0, 1}
            };
            for (int lv = 0; lv < levels.length && found.isEmpty(); lv++) {
            log("gate scan level " + lv);
            int tN = levels[lv][0], tZ = levels[lv][1], tJ = levels[lv][2], tS = levels[lv][3];
            for (String n : names) {
                if (n == null || n.length() > 40) continue;
                int dot = n.lastIndexOf('.');
                if (dot <= 0 || dot + 1 >= n.length()) continue;
                String simple = n.substring(dot + 1);
                boolean obf = false;
                for (int i = 0; i < simple.length(); i++) {
                    if (simple.charAt(i) > 0x7F) { obf = true; break; }
                }
                if (!obf) continue;
                try {
                    Class<?> c = Class.forName(n, false, cl);
                    int z = 0, j = 0, s = 0, v = 0, natives = 0;
                    for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                        if (!Modifier.isNative(m.getModifiers())) continue;
                        natives++;
                        Class<?> rt = m.getReturnType();
                        if (rt == boolean.class) z++;
                        else if (rt == long.class) j++;
                        else if (rt == String.class) s++;
                        else if (rt == void.class) v++;
                    }
                    if (natives >= tN && z >= tZ && j >= tJ && s >= tS) {
                        int score = z + j * 2 + s * 3;
                        log("gate candidate " + n + " natives=" + natives + " Z=" + z + " J=" + j + " S=" + s + " V=" + v);
                        int at = found.size();
                        for (int k = 0; k < scores.size(); k++) { if (score > scores.get(k)) { at = k; break; } }
                        found.add(at, c);
                        scores.add(at, score);
                    }
                } catch (Throwable ignored) {
                }
            }
            }
            log("gate ranked candidates: " + found.size());
            return found;
        } catch (Throwable t) {
            log("gate discovery error: " + t);
            return new java.util.ArrayList<Class<?>>();
        }
    }

    private static String appApkPath() {
        try {
            android.content.Context ctx = android.app.AndroidAppHelper.currentApplication();
            if (ctx == null) return null;
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).applicationInfo.sourceDir;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        String pkg = lp.packageName;
        if (!PKG_MAIN.equals(pkg) && !PKG_CANARY.equals(pkg)) {
            return;
        }
        log("loading into " + pkg + " pid=" + android.os.Process.myPid());
        // self-heal: a stale VIP-only cache poisons the next launch (file list 0/0)
        try {
            java.io.File dir = new java.io.File("/data/user/0/" + pkg + "/files");
            java.io.File data = new java.io.File(dir, "data");
            if (data.exists() && data.delete()) {
                log("removed stale cache " + data);
            }
            // 注意：不要放空占位文件——空内容会让账号面板拿不到会员类型/注册时间（实测 pass 6/8）
        } catch (Throwable ignored) {
        }
        try {
            String apkPath = (lp.appInfo != null && lp.appInfo.sourceDir != null)
                    ? lp.appInfo.sourceDir : appApkPath();
            java.util.List<Class<?>> cands = findGateCandidates(lp.classLoader, apkPath);
            if (cands.isEmpty()) {
                try {
                    cands.add(XposedHelpers.findClass(VIP_CLASS, lp.classLoader));
                    log("gate discovery failed, fallback to known name");
                } catch (Throwable ignored) {
                }
            }
            int n = 0;
            for (Class<?> vip : cands) {
            final boolean VER_MATCH = VIP_CLASS.equals(vip.getName());
            int nBefore = n;
            for (Method m : vip.getDeclaredMethods()) {
                if (!Modifier.isNative(m.getModifiers())) continue;
                Class<?> rt = m.getReturnType();
                if (rt == boolean.class) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            HIT_Z.incrementAndGet();
                            hit(m.getName());
                            if (CONF_GATE_STOCK) return;      // 对照实验：全部门回原生值
                            if (CONF_DEX_STOCK && (DEX_ACTIVE || onApkOrDexPage())) return;   // Dex/APK 页：回原生值
                            if (GUARD.get()) return;
                            if (APP_LIST_ACTIVE) return;
                            // 插件页「原版」旁路期间：门值回原生，让 MT 的插件下载/校验走真实分支
                            if (System.currentTimeMillis() < PluginLocal.BYPASS_UNTIL) return;      // 列表页：一律原生值（版本无关）
                            if (inLearnedCaller()) return;
                            if (!isMainThread()) return;
                            if (viaDataLayer()) return;
                            if (CALLS.get() < 40) {
                                CALLS.set(CALLS.get() + 1);
                                try {
                                    StackTraceElement[] st = Thread.currentThread().getStackTrace();
                                    StringBuilder sb = new StringBuilder();
                                    for (int i = 6; i < st.length && i < 11; i++) {
                                        sb.append(st[i].getClassName()).append('.').append(st[i].getMethodName()).append(" < ");
                                    }
                                    log("gate " + m.getName() + " from " + sb);
                                } catch (Throwable ignored) {
                                }
                            }
                            p.setResult(Boolean.TRUE);
                        }
                    });
                } else if (rt == long.class) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            HIT_J.incrementAndGet();
                            hit(m.getName());
                            if (!isMainThread()) return;
                            if (viaDataLayer()) return;
                            p.setResult(FAR_FUTURE);
                        }
                    });
                } else if (rt == String.class) {
                    final String val = (!VER_MATCH || m.getName().charAt(0) == 0x06dc) ? ACCOUNT_TEXT : VIP_TEXT;
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            HIT_S.incrementAndGet();
                            hit(m.getName());
                            if (!isMainThread()) return;
                            if (viaDataLayer()) return;
                            p.setResult(val);
                        }
                    });
                } else {
                    continue;
                }
                n++;
            }
            int got = n - nBefore;
            log("gate candidate " + vip.getName() + " hooks=" + got + " matched=" + VER_MATCH);
            if (got > 0) { VERSION_MATCHED = VER_MATCH; log("gate class = " + vip.getName()); }
            if (got >= 5) break;
            }
            log("VIP hooks installed: " + n + " [build 1.26]");
            registerDumpReceiver();
            startPullWatcher();
            scheduleSelfCheck();
            // 日志入口改由独立页面 LogActivity 提供（LSPosed 模块页「启动」打开）
        } catch (Throwable t) {
            log("VIP class hook failed: " + t);
            return;
        }
        try {
            Class<?> c = XposedHelpers.findClass(APPCACHE_CLASS, lp.classLoader);
            int n = 0;
            for (final Method m : c.getDeclaredMethods()) {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        GUARD.set(Boolean.TRUE);
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        GUARD.set(Boolean.FALSE);
                    }
                });
                n++;
            }
            log("app-list guard installed: " + n);
        } catch (Throwable t) {
            log("app-list helper not found: " + t);
        }
        hookResources(lp.classLoader);
        hookDialogs(lp.classLoader);
        hookDataFileOpen(lp.classLoader);
        hookActivityInject(lp.classLoader);
        try {
            NetSpy.install(lp.classLoader);
        } catch (Throwable t) {
            log("net spy failed: " + t);
        }
    }

    /** Replace MT's own "installed apps" page with our own list view, injected in-process. */
    private void hookActivityInject(ClassLoader cl) {
        try {
            Class<?> actCls = Class.forName("android.app.Activity", false, cl);
            XC_MethodHook onResume = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        Object o = p.thisObject;
                        if (!(o instanceof android.app.Activity)) return;
                        final android.app.Activity a = (android.app.Activity) o;
                        String cn = a.getClass().getName();
                        // 调试：/sdcard/MT2/.open_dex 存在时直接拉起 Dex 编辑器（跳过系统选择器）
                        try {
                            java.io.File mk = new java.io.File("/sdcard/MT2/.open_dex");
                            if (mk.exists()) {
                                mk.delete();
                                android.content.Intent it = new android.content.Intent();
                                it.setClassName(a.getPackageName(), DEXACT_CLASS);
                                it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                                a.startActivity(it);
                                log("debug: launched dex editor directly");
                            }
                        } catch (Throwable t) {
                            log("debug launch failed: " + t);
                        }
                        try {
                            CharSequence ttl = a.getTitle();
                            String ts = ttl == null ? "" : ttl.toString();
                            boolean dex = ts.contains(".apk") || ts.contains("Dex编辑器")
                                    || ts.contains("classes.dex") || ts.contains("Dex 编辑器");
                            if (dex != DEX_ACTIVE) {
                                DEX_ACTIVE = dex;
                                log("dex page: " + dex + " (" + ts + ")");
                            }
                        } catch (Throwable ignored) {
                        }
                        log("act: " + cn);
                        // 日志页点了「拉取日志」→ 这里把内存缓冲落一次盘（用户主动触发，非自动）
                        try {
                            java.io.File mark = new java.io.File(PULL_MARK);
                            if (mark.exists()) {
                                mark.delete();
                                dumpRing();
                            }
                        } catch (Throwable ignored) {
                        }
                        // 日志入口改为独立页面 LogActivity（LSPosed 模块页「启动」进入），这里不再注入
                        // 诊断用：错误弹窗 Activity（l.ۙᩳۢ）出现时把 intent 内容打出来，定位反编译门禁
                        if (ERRACT_CLASS.equals(cn)) {
                            try {
                                android.content.Intent it = a.getIntent();
                                android.os.Bundle b = it != null ? it.getExtras() : null;
                                if (b != null) {
                                    StringBuilder sb = new StringBuilder();
                                    for (String k : b.keySet()) {
                                        Object v = b.get(k);
                                        sb.append(k).append('=');
                                        if (v instanceof Throwable) {
                                            Throwable t = (Throwable) v;
                                            java.io.StringWriter sw = new java.io.StringWriter();
                                            t.printStackTrace(new java.io.PrintWriter(sw));
                                            String full = sw.toString();
                                            sb.append(full.length() > 1800 ? full.substring(0, 1800) : full);
                                        } else {
                                            sb.append(v);
                                        }
                                        sb.append(" | ");
                                    }
                                    log("ERRDIALOG: " + sb);
                                } else {
                                    log("ERRDIALOG: no extras, action=" + (it != null ? it.getAction() : null));
                                }
                            } catch (Throwable t) {
                                log("ERRDIALOG probe failed: " + t);
                            }
                        }
                        boolean byName = APPACT_CLASS.equals(cn);
                        boolean byText = false;
                        try {
                            android.view.View root = a.getWindow() == null ? null : a.getWindow().getDecorView();
                            if (root != null && containsText(root, "已安装应用")
                                    && (containsText(root, "用户应用") || containsText(root, "系统应用"))) {
                                byText = true;
                            }
                        } catch (Throwable ignored) {
                        }
                        final boolean isAppList = byName || byText;
                        APP_LIST_ACTIVE = isAppList;
                        reloadConf();
                        final boolean maybePlugin = cn.startsWith("l.");
                        if (!isAppList && !maybePlugin) return;
                        // MT sets its own content view after super.onResume(); replace it once settled.
                        a.getWindow().getDecorView().postDelayed(new Runnable() {
                            public void run() {
                                try {
                                    if (!isAppList) {
                                        // 插件管理页：标题/标签里有「插件管理」才替换（避开混淆类名匹配）
                                        if (!containsText(a.getWindow().getDecorView(), "插件管理")) return;
                                        if (!CONF_INJECT_PLUGIN) return;
                                        if (System.currentTimeMillis() < PluginLocal.BYPASS_UNTIL) {
                                            log("plugin page: bypass window active (MT original UI)");
                                            return;
                                        }
                                        a.setContentView(PluginLocal.build(a));
                                        log("injected plugin page into " + a.getClass().getName());
                                        return;
                                    }
                                    if (!CONF_INJECT_LIST) return;
                                    if (System.currentTimeMillis() < YgList.BYPASS_UNTIL) {
                                        log("app list: bypass window -> native list");
                                        return;
                                    }
                                    a.setContentView(YgList.build(a));
                                    log("injected YG view into " + a.getClass().getName());
                                } catch (Throwable t) {
                                    log("inject failed: " + t);
                                }
                            }
                        }, 400);
                    } catch (Throwable t) {
                        log("inject schedule failed: " + t);
                    }
                }
            };
            XposedBridge.hookAllMethods(actCls, "onCreate", onResume);
            XposedBridge.hookAllMethods(actCls, "onResume", onResume);
            XposedBridge.hookAllMethods(actCls, "onPause", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    APP_LIST_ACTIVE = false;
                }
            });
            XposedBridge.hookAllMethods(actCls, "onDestroy", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    DEX_ACTIVE = false;
                }
            });
            log("activity injector installed");
        } catch (Throwable t) {
            log("activity injector failed: " + t);
        }
    }

    private static boolean looksLikeAppList(android.app.Activity a) {
        try {
            if (APPACT_CLASS.equals(a.getClass().getName())) return true;
        } catch (Throwable ignored) {
        }
        try {
            CharSequence t = a.getTitle();
            if (t != null && t.toString().contains("已安装应用")) return true;
        } catch (Throwable ignored) {
        }
        try {
            return containsText(a.getWindow().getDecorView(), "已安装应用");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean containsText(android.view.View v, String needle) {
        if (v == null) return false;
        if (v instanceof android.widget.TextView) {
            CharSequence c = ((android.widget.TextView) v).getText();
            if (c != null && c.toString().contains(needle)) return true;
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (containsText(g.getChildAt(i), needle)) return true;
            }
        }
        return false;
    }

    /**
     * MT maps the synthetic account type to a string resource id; that lookup resolves to -1 and
     * Resources.getString(-1) throws NotFoundException, killing the activity when the account
     * panel opens. Return a safe fallback for that sentinel id only.
     */
    private void hookResources(ClassLoader cl) {
        int n = 0;
        try {
            Class<?> res = Class.forName("android.content.res.Resources", false, cl);
            for (final java.lang.reflect.Method m : res.getDeclaredMethods()) {
                String name = m.getName();
                if (!name.equals("getString") && !name.equals("getText")) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length != 1 || pt[0] != int.class) continue;
                final boolean isText = name.equals("getText");
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            Object a = p.args.length > 0 ? p.args[0] : null;
                            if (a instanceof Integer && ((Integer) a) == -1) {
                                p.setResult(isText ? new android.text.SpannableString("VIP") : "VIP");
                            }
                        }
                    });
                    n++;
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            log("resources guard failed: " + t);
        }
        log("resources guard installed: " + n);
    }
}
