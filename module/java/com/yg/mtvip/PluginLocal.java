package com.yg.mtvip;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** 本地插件页：本地 APK 扫描 + 已安装插件，替代 MT 的服务器插件目录。 */
public final class PluginLocal {

    private static final String[] DIRS = new String[]{
            "/sdcard/MT2/plugins",
            "/sdcard/Android/data/bin.mt.plus/files/plugins",
            "/sdcard/Download",
            "/sdcard/MT2",
    };

    private final Activity act;
    private final List<File> files = new ArrayList<File>();
    private final List<File> shownFiles = new ArrayList<File>();
    private final List<Object> rows = new ArrayList<Object>();
    private final List<Item> shownInstalled = new ArrayList<Item>();
    private final java.util.Map<File, String[]> meta = new java.util.HashMap<File, String[]>();
    private android.widget.EditText search;
    private int sort = 0; // 0=名称 1=大小 2=时间
    private final List<Item> installed = new ArrayList<Item>();
    private final Adapter adapter = new Adapter();
    private TextView status;
    private ListView list;
    private final java.util.Map<String, String> conf = new java.util.LinkedHashMap<String, String>();
    private LinearLayout settingsRow;

    private void loadConf() {
        conf.clear();
        conf.put("injectList", "on");
        conf.put("injectPlugin", "on");
        conf.put("dex", "on");
        conf.put("gate", "vip");
        conf.put("updateRepo", "fyhbauyg/MTVipUnlock");
        try {
            java.io.File f = new java.io.File("/sdcard/MT2/mtvip.conf");
            if (f.exists()) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    int i = line.indexOf('=');
                    if (i > 0) conf.put(line.substring(0, i).trim(), line.substring(i + 1).trim());
                }
                r.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private void saveConf() {
        try {
            new java.io.File("/sdcard/MT2").mkdirs();
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, String> e : conf.entrySet()) {
                sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            }
            java.io.FileWriter w = new java.io.FileWriter("/sdcard/MT2/mtvip.conf");
            w.write(sb.toString());
            w.close();
            Toast.makeText(act, "已保存，重新进入页面生效", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(act, "保存失败: " + t, Toast.LENGTH_LONG).show();
        }
    }

    private Button toggle(final String key, final String onVal, final String offVal, String labelOn, String labelOff) {
        final Button b = new Button(act);
        b.setTextSize(10);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        final String lo = labelOn, lf = labelOff;
        boolean on = onVal.equals(conf.get(key));
        b.setText((on ? lo : lf));
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean nowOn = onVal.equals(conf.get(key));
                conf.put(key, nowOn ? offVal : onVal);
                b.setText(nowOn ? lf : lo);
                saveConf();
            }
        });
        return b;
    }
    private int tab = 0; // 0=本地 APK, 1=已安装插件
    private boolean onlyUpdates = false;
    private int category = 0; // 0=全部 1=去广告 2=签名 3=汉化 4=工具 5=其他

    private static final String[][] CATS = new String[][]{
            {"去广告", "ad", "净化"},
            {"签名", "sign", "证书", "ks"},
            {"汉化", "中文", "zh"},
            {"工具", "tool", "助手", "辅助"},
    };

    private String[] catNames = {"全部", "去广告", "签名", "汉化", "工具", "其他"};

    private int catOf(File f) {
        String hay = (f.getName() + " ").toLowerCase();
        String[] m = meta.get(f);
        if (m != null && m.length > 0 && m[0] != null) hay = hay + m[0].toLowerCase();
        for (int i = 0; i < CATS.length; i++) {
            for (String k : CATS[i]) {
                if (hay.contains(k.toLowerCase())) return i + 1;
            }
        }
        return 5;
    }

    private long localCode(File f) {
        String[] m = meta.get(f);
        if (m == null || m.length < 3 || m[2] == null) return -1;
        int i = m[2].lastIndexOf('(');
        int j = m[2].lastIndexOf(')');
        if (i < 0 || j <= i) return -1;
        try {
            return Long.parseLong(m[2].substring(i + 1, j).trim());
        } catch (Throwable t) {
            return -1;
        }
    }

    private boolean hasUpdate(File f) {
        try {
            String[] m = meta.get(f);
            if (m == null || m.length < 2 || m[1] == null || m[1].length() == 0) return false;
            long lc = localCode(f);
            if (lc < 0) return false;
            long ic = act.getPackageManager().getPackageInfo(m[1], 0).getLongVersionCode();
            return lc > ic;
        } catch (Throwable t) {
            return false;
        }
    }

    private int countUpdates() {
        int n = 0;
        for (File f : files) if (hasUpdate(f)) n++;
        return n;
    }
    /** 置 true 后跳过注入一次，让 MT 显示它自己的插件页（走真实服务器，用来下插件） */
    public static volatile boolean BYPASS_ONCE = false;
    /** 到该时间戳之前不再注入（让 MT 显示自己的插件页，走真实服务器下插件） */
    public static volatile long BYPASS_UNTIL = 0L;

    static final class Item {
        String label, pkg, version;
        long code;
        boolean plugin;
    }

    private PluginLocal(Activity a) {
        this.act = a;
    }

    static View build(Activity a) {
        return new PluginLocal(a).create();
    }

    private View create() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF1B1B1B);
        root.setPadding(0, dp(28), 0, 0);

        LinearLayout bar = new LinearLayout(act);
        final LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(actions);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(10), dp(12), dp(6));

        Button back = new Button(act);
        back.setText("‹");
        back.setTextSize(14);
        back.setMinWidth(0);
        back.setMinimumWidth(0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { act.onBackPressed(); } catch (Throwable ignored) { }
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(act);
        title.setText("插件中心（本地）");
        title.setTextSize(16);
        title.setTextColor(0xFFEEEEEE);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button sortBtn = new Button(act);
        sortBtn.setText("排序");
        sortBtn.setTextSize(11);
        sortBtn.setMinWidth(0);
        sortBtn.setMinimumWidth(0);
        sortBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sort = (sort + 1) % 3;
                ((Button) v).setText("排序");
                reload();
            }
        });
        actions.addView(sortBtn, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));

        Button online = new Button(act);
        online.setText("原版");
        online.setTextSize(11);
        online.setMinWidth(0);
        online.setMinimumWidth(0);
        online.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                BYPASS_ONCE = true;
                BYPASS_UNTIL = System.currentTimeMillis() + 20000L;
                Toast.makeText(act, "切到 MT 原版插件页（联网 20 秒）", Toast.LENGTH_SHORT).show();
                try { act.recreate(); } catch (Throwable ignored) { }
            }
        });
        actions.addView(online, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));

        Button rescan = new Button(act);
        rescan.setText("刷新");
        rescan.setTextSize(12);
        rescan.setMinWidth(0);
        rescan.setMinimumWidth(0);
        rescan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { reload(); }
        });

        Button allInst = new Button(act);
        allInst.setText("全装");
        allInst.setTextSize(12);
        allInst.setMinWidth(0);
        allInst.setMinimumWidth(0);
        allInst.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final java.util.List<File> todo = new java.util.ArrayList<File>(shownFiles);
                if (todo.isEmpty()) {
                    Toast.makeText(act, "没有可安装的 APK", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(act, "开始逐个安装 " + todo.size() + " 个…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    public void run() {
                        int ok = 0, fail = 0;
                        for (File f : todo) {
                            if (installSync(f)) ok++; else fail++;
                        }
                        final String msg = "安装完成：成功 " + ok + " · 失败 " + fail;
                        act.runOnUiThread(new Runnable() {
                            public void run() { Toast.makeText(act, msg, Toast.LENGTH_LONG).show(); }
                        });
                    }
                }, "yg-install-all").start();
            }
        });
        actions.addView(allInst, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));

        Button export = new Button(act);
        export.setText("导出");
        export.setTextSize(12);
        export.setMinWidth(0);
        export.setMinimumWidth(0);
        export.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final java.util.List<File> todo = new java.util.ArrayList<File>(shownFiles);
                new Thread(new Runnable() {
                    public void run() {
                        StringBuilder sb = new StringBuilder("file,path,size,label,package,version,category,frozen\n");
                        java.util.Set<String> disabled = new java.util.HashSet<String>();
                        try {
                            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "pm list packages -d"});
                            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
                            String l;
                            while ((l = r.readLine()) != null) {
                                l = l.trim();
                                if (l.startsWith("package:")) disabled.add(l.substring(8));
                            }
                            p.waitFor();
                        } catch (Throwable ignored) {
                        }
                        for (File f : todo) {
                            String[] m = meta.get(f);
                            String label = m != null && m.length > 0 && m[0] != null ? m[0] : f.getName();
                            String pkg = m != null && m.length > 1 && m[1] != null ? m[1] : "";
                            String ver = m != null && m.length > 2 && m[2] != null ? m[2] : "";
                            sb.append(csv(f.getName())).append(',')
                              .append(csv(f.getAbsolutePath())).append(',')
                              .append(f.length()).append(',')
                              .append(csv(label)).append(',')
                              .append(csv(pkg)).append(',')
                              .append(csv(ver)).append(',')
                              .append(csv(catNames[catOf(f)])).append(',')
                              .append(pkg != null && disabled.contains(pkg) ? "1" : "0").append('\n');
                        }
                        String path = "/sdcard/MT2/plugins.csv";
                        String msg;
                        try {
                            java.io.FileWriter w = new java.io.FileWriter(path);
                            w.write(sb.toString());
                            w.close();
                            msg = "已导出 " + todo.size() + " 行 → " + path;
                        } catch (Throwable t) {
                            msg = "导出失败: " + t;
                        }
                        try {
                            de.robv.android.xposed.XposedBridge.log("MTVIP: export -> " + msg);
                        } catch (Throwable ignored) {
                        }
                        final String fm = msg;
                        act.runOnUiThread(new Runnable() {
                            public void run() { Toast.makeText(act, fm, Toast.LENGTH_LONG).show(); }
                        });
                    }
                }, "yg-export").start();
            }
        });
        actions.addView(export, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));

        loadConf();
        settingsRow = new LinearLayout(act);
        settingsRow.setOrientation(LinearLayout.HORIZONTAL);
        settingsRow.setVisibility(View.GONE);
        settingsRow.addView(toggle("injectList", "on", "off", "列表注入", "列表原生"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsRow.addView(toggle("injectPlugin", "on", "off", "插件注入", "插件原生"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsRow.addView(toggle("dex", "on", "off", "Dex兼容", "Dex关"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsRow.addView(toggle("gate", "vip", "stock", "VIP开", "VIP关"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Button updBtn = new Button(act);
        updBtn.setText("检查更新");
        updBtn.setTextSize(10);
        updBtn.setMinWidth(0);
        updBtn.setMinimumWidth(0);
        updBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(final View v) {
                final String pending = (String) v.getTag();
                if (pending != null && pending.length() > 0) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(pending));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(i);
                    } catch (Throwable t) {
                        Toast.makeText(act, "打开失败: " + t, Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                final String repo = conf.get("updateRepo");
                if (repo == null || repo.trim().length() == 0) {
                    Toast.makeText(act, "未配置 updateRepo=owner/repo（写进 /sdcard/MT2/mtvip.conf）", Toast.LENGTH_LONG).show();
                    return;
                }
                ((Button) v).setText("检查中…");
                new Thread(new Runnable() {
                    public void run() {
                        String msg;
                        String url = "";
                        try {
                            java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                                    new java.net.URL("https://api.github.com/repos/" + repo.trim() + "/releases/latest").openConnection();
                            c.setConnectTimeout(8000);
                            c.setReadTimeout(8000);
                            c.setRequestProperty("User-Agent", "MTVip");
                            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream()));
                            StringBuilder sb = new StringBuilder();
                            String l;
                            while ((l = r.readLine()) != null) sb.append(l);
                            r.close();
                            String body = sb.toString();
                            String tag = pick(body, "\"tag_name\":\"", "\"");
                            url = pick(body, "\"html_url\":\"", "\"");
                            String cur = act.getPackageManager().getPackageInfo("com.yg.mtvip", 0).versionName;
                            if (tag == null || tag.length() == 0) {
                                msg = "没拿到版本号（接口返回异常）";
                            } else if (cmpVer(tag, cur) > 0) {
                                msg = "发现新版本 " + tag + "，点「下载 " + tag + "」";
                            } else {
                                msg = "已是最新 " + cur;
                                url = "";
                            }
                        } catch (java.io.FileNotFoundException fnf) {
                            msg = "仓库还没有发布 Release（404），发版后再试";
                        } catch (Throwable t) {
                            msg = "检查失败: " + t;
                        }
                        flog("update check(" + repo.trim() + ") -> " + msg);
                        final String fm = msg;
                        final String fu = url;
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                Toast.makeText(act, fm, Toast.LENGTH_LONG).show();
                                ((Button) v).setText(fu.length() > 0 ? "去下载" : "检查更新");
                                v.setTag(fu.length() > 0 ? fu : null);
                            }
                        });
                    }
                }, "yg-update").start();
            }
        });
        settingsRow.addView(updBtn, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(settingsRow);

        Button setBtn = new Button(act);
        setBtn.setText("设置");
        setBtn.setTextSize(12);
        setBtn.setMinWidth(0);
        setBtn.setMinimumWidth(0);
        setBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                settingsRow.setVisibility(settingsRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        actions.addView(setBtn, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button upBtn = new Button(act);
        upBtn.setText("更新");
        upBtn.setTextSize(11);
        upBtn.setMinWidth(0);
        upBtn.setMinimumWidth(0);
        upBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onlyUpdates = !onlyUpdates;
                ((Button) v).setText(onlyUpdates ? "全部" : "更新");
                applyFilter();
                Toast.makeText(act, onlyUpdates ? "只显示可更新的 APK（点「全装」可一次升级）" : "显示全部 APK", Toast.LENGTH_SHORT).show();
            }
        });
        actions.addView(upBtn, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button catBtn = new Button(act);
        catBtn.setText("分类");
        catBtn.setTextSize(11);
        catBtn.setMinWidth(0);
        catBtn.setMinimumWidth(0);
        catBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                category = (category + 1) % catNames.length;
                ((Button) v).setText("分类");
                applyFilter();
            }
        });
        actions.addView(catBtn, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));

        Button logBtn = new Button(act);
        logBtn.setText("日志");
        logBtn.setTextSize(11);
        logBtn.setMinWidth(0);
        logBtn.setMinimumWidth(0);
        logBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String msg;
                try {
                    String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date());
                    java.io.File src = new java.io.File("/sdcard/MT2/mtvip.log");
                    if (!src.exists()) {
                        msg = "还没有日志（先打开一次 MT 生成）";
                    } else {
                        java.io.File dir = new java.io.File("/sdcard/Download");
                        if (!dir.exists()) dir = new java.io.File("/sdcard/MT2");
                        java.io.File dst = new java.io.File(dir, "mtvip-" + ts + ".log");
                        java.io.FileInputStream in = new java.io.FileInputStream(src);
                        java.io.FileOutputStream out = new java.io.FileOutputStream(dst);
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        in.close();
                        out.close();
                        msg = "已导出 → " + dst.getAbsolutePath();
                    }
                } catch (Throwable t) {
                    msg = "导出失败: " + t;
                }
                Toast.makeText(act, msg, Toast.LENGTH_LONG).show();
                flog("log export -> " + msg);
            }
        });
        logBtn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                StringBuilder sb = new StringBuilder();
                try {
                    java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/sdcard/MT2/mtvip.log"));
                    java.util.List<String> lines = new java.util.ArrayList<String>();
                    String l;
                    while ((l = r.readLine()) != null) {
                        lines.add(l);
                        if (lines.size() > 20) lines.remove(0);
                    }
                    r.close();
                    for (String s : lines) sb.append(s).append('\n');
                } catch (Throwable t) {
                    sb.append("读取失败: ").append(t);
                }
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("mtvip.log", sb.toString()));
                    Toast.makeText(act, "最近 20 行已复制到剪贴板", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(act, "复制失败: " + t, Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        actions.addView(logBtn, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        // 放到最前面，保证不用横向滑动就能看到
        actions.removeView(logBtn);
        actions.addView(logBtn, 0, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        actions.addView(rescan, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(bar);
        root.addView(hsv);

        LinearLayout tabs = new LinearLayout(act);
        tabs.setPadding(dp(12), 0, dp(12), dp(4));
        tabs.addView(btn("本地 APK", new View.OnClickListener() {
            public void onClick(View v) { tab = 0; reload(); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(btn("已安装插件", new View.OnClickListener() {
            public void onClick(View v) { tab = 1; reload(); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(tabs);

        search = new android.widget.EditText(act);
        search.setSingleLine(true);
        search.setHint("搜索名称 / 包名");
        search.setTextSize(13);
        search.setTextColor(0xFFEEEEEE);
        search.setHintTextColor(0xFF888888);
        search.setPadding(dp(12), 0, dp(12), dp(4));
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(); }
            public void afterTextChanged(android.text.Editable s) { }
        });
        root.addView(search);

        status = new TextView(act);
        status.setTextColor(0xFFAAAAAA);
        status.setTextSize(11);
        status.setPadding(dp(12), 0, dp(12), dp(6));
        root.addView(status);

        list = new ListView(act);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                log("plugin row click tab=" + tab + " pos=" + pos);
                if (tab == 0) {
                    Object ro = rows.get(pos);
                    if (ro instanceof File) install((File) ro);
                } else {
                    Item it = shownInstalled.get(pos);
                    try {
                        Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(Uri.parse("package:" + it.pkg));
                        act.startActivity(i);
                    } catch (Throwable t) {
                        Toast.makeText(act, it.pkg, Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (tab == 0) {
                    Object ro2 = rows.get(pos);
                    if (!(ro2 instanceof File)) return true;
                    File f = (File) ro2;
                    try {
                        ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("path", f.getAbsolutePath()));
                        Toast.makeText(act, "已复制路径：" + f.getName(), Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        reload();
        return root;
    }

    private Button btn(String text, View.OnClickListener l) {
        Button b = new Button(act);
        b.setText(text);
        b.setTextSize(12);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void reload() {
        files.clear();
        installed.clear();
        if (tab == 0) {
            for (String d : DIRS) collect(new File(d), 0);
            Collections.sort(files, new Comparator<File>() {
                public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            if (status != null) {
                int up = countUpdates();
                status.setText("本地 " + files.size() + " 个 APK · 可更新 " + up + " · 分类:" + catNames[category]
                        + " · 显示 " + shownFiles.size() + "（点=安装，长按=复制路径）");
            }
        } else {
            loadInstalled();
            Collections.sort(installed, new Comparator<Item>() {
                public int compare(Item a, Item b) { return a.label.compareToIgnoreCase(b.label); }
            });
            if (status != null) status.setText("已安装插件 " + installed.size() + " 个（点条目打开应用信息）");
        }
        applyFilter();
    }

    private void applyFilter() {
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase();
        shownFiles.clear();
        shownInstalled.clear();
        if (tab == 0) {
            for (File f : files) {
                String[] m = meta.get(f);
                String hay = (f.getName() + " " + (m != null && m[1] != null ? m[1] : "")).toLowerCase();
                if (onlyUpdates && !hasUpdate(f)) continue;
                if (category != 0 && catOf(f) != category) continue;
                if (q.length() == 0 || hay.contains(q)) shownFiles.add(f);
            }
            Collections.sort(shownFiles, new Comparator<File>() {
                public int compare(File a, File b) {
                    if (sort == 1) return Long.compare(b.length(), a.length());
                    if (sort == 2) return Long.compare(b.lastModified(), a.lastModified());
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
        } else {
            for (Item it : installed) {
                String hay = (it.label + " " + it.pkg).toLowerCase();
                if (q.length() == 0 || hay.contains(q)) shownInstalled.add(it);
            }
            Collections.sort(shownInstalled, new Comparator<Item>() {
                public int compare(Item a, Item b) { return a.label.compareToIgnoreCase(b.label); }
            });
        }
        if (status != null) {
            if (tab == 0) {
                rows.clear();
                if (category == 0) {
                    for (int ci = 1; ci < catNames.length; ci++) {
                        int n = 0;
                        for (File f : shownFiles) if (catOf(f) == ci) n++;
                        if (n == 0) continue;
                        rows.add(catNames[ci] + " (" + n + ")");
                        for (File f : shownFiles) if (catOf(f) == ci) rows.add(f);
                    }
                } else {
                    rows.addAll(shownFiles);
                }
                status.setText("显示 " + shownFiles.size() + " / 共 " + files.size() + " 个 APK · 分类:"
                        + catNames[category] + (onlyUpdates ? " · 仅可更新" : "") + "（点=安装，长按=复制路径）");
            } else {
                status.setText("显示 " + shownInstalled.size() + " / 共 " + installed.size() + " 个已安装插件");
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void collect(File dir, int depth) {
        if (dir == null || depth > 2 || files.size() > 300) return;
        File[] kids = null;
        try { kids = dir.listFiles(); } catch (Throwable ignored) { }
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collect(f, depth + 1);
            else if (f.getName().toLowerCase().endsWith(".apk")) {
                files.add(f);
                meta.put(f, readApk(f));
            }
        }
    }

    private static void log(String s) {
        try {
            de.robv.android.xposed.XposedBridge.log("MTVIP: " + s);
        } catch (Throwable ignored) {
        }
    }

    /** 长按：安装（走 root 的 pm install）/ 复制路径 */
    private void askInstall(final File f) {
        log("askInstall " + f.getAbsolutePath());
        new android.app.AlertDialog.Builder(act)
                .setTitle(f.getName())
                .setMessage(f.getAbsolutePath())
                .setPositiveButton("安装 (root)", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        install(f);
                    }
                })
                .setNeutralButton("复制路径", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("path", f.getAbsolutePath()));
                            Toast.makeText(act, "已复制路径", Toast.LENGTH_SHORT).show();
                        } catch (Throwable ignored) {
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 同步安装（供「全装」批量用） */
    private boolean installSync(File f) {
        String out = exec("cp '" + f.getAbsolutePath() + "' /data/local/tmp/yg_install.apk && "
                + "pm install -r /data/local/tmp/yg_install.apk; rm -f /data/local/tmp/yg_install.apk");
        boolean ok = out != null && out.contains("Success");
        try {
            de.robv.android.xposed.XposedBridge.log("MTVIP: batch install(" + f.getName() + ") ok=" + ok);
        } catch (Throwable ignored) {
        }
        return ok;
    }

    private void install(final File f) {
        Toast.makeText(act, "安装中…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                String src = f.getAbsolutePath();
                String out = exec("cp '" + src + "' /data/local/tmp/yg_install.apk && "
                        + "pm install -r /data/local/tmp/yg_install.apk; rm -f /data/local/tmp/yg_install.apk");
                final String msg = out.length() > 160 ? out.substring(0, 160) : out;
                try {
                    de.robv.android.xposed.XposedBridge.log("MTVIP: install(" + f.getName() + ") -> " + msg.replace('\n', ' '));
                } catch (Throwable ignored) {
                }
                act.runOnUiThread(new Runnable() {
                    public void run() {
                        Toast.makeText(act, msg.trim(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "yg-install").start();
    }

    private String exec(String cmd) {
        StringBuilder sb = new StringBuilder();
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            p.waitFor();
        } catch (Throwable t) {
            sb.append("exec failed: ").append(t);
        }
        String s = sb.toString().trim();
        return s.length() == 0 ? "(no output)" : s;
    }

    /** 用 PackageManager 解析 APK 文件本身的包名/版本/名称（不需要 root） */
    /** 写一条到 /sdcard/MT2/mtvip.log（与模块主日志同一文件，前缀区分来源） */
    private static void flog(String s) {
        try {
            de.robv.android.xposed.XposedBridge.log("MTVIP: " + s);
        } catch (Throwable ignored) {
        }
        try {
            java.io.FileWriter w = new java.io.FileWriter("/sdcard/MT2/mtvip.log", true);
            w.write(new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS").format(new java.util.Date())
                    + " [" + android.os.Process.myPid() + "] plugin: " + s + "\n");
            w.close();
        } catch (Throwable ignored) {
        }
    }

    private static String pick(String body, String a, String b) {
        int i = body.indexOf(a);
        if (i < 0) return "";
        i += a.length();
        int j = body.indexOf(b, i);
        if (j < 0) return "";
        return body.substring(i, j);
    }

    /** 版本号比较：v1.2.3 vs 1.2.10 → 后者大 */
    private static int cmpVer(String x, String y) {
        String[] a = x.replaceAll("[^0-9.]", "").split("\\.");
        String[] b = y.replaceAll("[^0-9.]", "").split("\\.");
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int ai = i < a.length && a[i].length() > 0 ? Integer.parseInt(a[i]) : 0;
            int bi = i < b.length && b[i].length() > 0 ? Integer.parseInt(b[i]) : 0;
            if (ai != bi) return ai > bi ? 1 : -1;
        }
        return 0;
    }

    private static String csv(String s) {
        if (s == null) return "";
        if (s.indexOf(',') < 0 && s.indexOf('"') < 0 && s.indexOf('\n') < 0) return s;
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    private String[] readApk(File f) {
        try {
            PackageManager pm = act.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.GET_META_DATA);
            if (pi == null) return null;
            ApplicationInfo ai = pi.applicationInfo;
            String label = f.getName();
            if (ai != null) {
                try {
                    ai.sourceDir = f.getAbsolutePath();
                    ai.publicSourceDir = f.getAbsolutePath();
                    label = String.valueOf(ai.loadLabel(pm));
                } catch (Throwable ignored) {
                }
            }
            String ver = pi.versionName == null ? "?" : pi.versionName;
            return new String[]{label, pi.packageName, ver + " (" + pi.getLongVersionCode() + ")"};
        } catch (Throwable t) {
            return null;
        }
    }

    private void loadInstalled() {
        try {
            PackageManager pm = act.getPackageManager();
            List<PackageInfo> packs = pm.getInstalledPackages(PackageManager.GET_META_DATA);
            for (PackageInfo pi : packs) {
                ApplicationInfo ai = pi.applicationInfo;
                if (ai == null) continue;
                boolean plugin = isPlugin(pi, ai);
                if (!plugin) continue;
                Item it = new Item();
                it.pkg = pi.packageName;
                it.label = String.valueOf(ai.loadLabel(pm));
                it.version = pi.versionName == null ? "" : pi.versionName;
                it.code = pi.getLongVersionCode();
                it.plugin = true;
                installed.add(it);
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean isPlugin(PackageInfo pi, ApplicationInfo ai) {
        String p = pi.packageName == null ? "" : pi.packageName.toLowerCase();
        if (p.contains("mt.plugin") || p.contains("mtplugin") || p.startsWith("bin.mt.plugin")) return true;
        try {
            Bundle md = ai.metaData;
            if (md != null) {
                for (String k : new String[]{"mt.plugin", "mtplugin", "mt_plugin", "MTPlugin"}) {
                    if (md.containsKey(k)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density);
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return tab == 0 ? rows.size() : shownInstalled.size(); }
        public Object getItem(int i) { return tab == 0 ? rows.get(i) : shownInstalled.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout col;
            if (convert == null) {
                col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(14), dp(10), dp(14), dp(10));
                TextView t1 = new TextView(act);
                t1.setTag("n");
                t1.setTextSize(15);
                t1.setTextColor(0xFFEEEEEE);
                TextView t2 = new TextView(act);
                t2.setTag("p");
                t2.setTextSize(11);
                t2.setTextColor(0xFF9A9A9A);
                col.addView(t1);
                col.addView(t2);
            } else {
                col = (LinearLayout) convert;
            }
            if (tab == 0) {
                Object ro = rows.get(pos);
                if (ro instanceof String) {
                    ((TextView) col.findViewWithTag("n")).setText((String) ro);
                    ((TextView) col.findViewWithTag("n")).setTextSize(13);
                    ((TextView) col.findViewWithTag("n")).setTextColor(0xFF8AB4F8);
                    ((TextView) col.findViewWithTag("p")).setText("");
                    return col;
                }
                File f = (File) ro;
                String[] m = meta.get(f);
                String name = m != null && m[0] != null ? m[0] : f.getName();
                String sub = m != null && m[1] != null
                        ? (m[1] + "  ·  " + m[2] + "  ·  " + String.format("%.2f MB", f.length() / 1048576.0))
                        : String.format("%.2f MB  ·  %s", f.length() / 1048576.0, f.getAbsolutePath());
                ((TextView) col.findViewWithTag("n")).setText(name);
                ((TextView) col.findViewWithTag("p")).setText(sub);
            } else {
                Item it = shownInstalled.get(pos);
                ((TextView) col.findViewWithTag("n")).setText(it.label);
                ((TextView) col.findViewWithTag("p")).setText(it.pkg + "  ·  " + it.version + " (" + it.code + ")");
            }
            return col;
        }
    }
}
