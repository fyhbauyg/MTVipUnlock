package com.yg.mtvip;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** 注入到 MT「已安装应用」页里的自建列表视图：自枚举、自渲染，绕开 MT 的 VIP 数据管线。 */
public final class YgList {

    private static final int MODE_USER = 0;
    private static final int MODE_SYSTEM = 1;
    private static final int MODE_ALL = 2;

    private final Activity act;
    private final List<Item> all = new ArrayList<Item>();
    private final List<Item> shown = new ArrayList<Item>();
    private final Adapter adapter = new Adapter();
    private EditText search;
    private TextView status;
    private ListView list;
    /** 到该时间戳之前不注入（点「原版」后 5 分钟，期间 MT 自己渲染列表） */
    public static volatile long BYPASS_UNTIL = 0L;
    private android.os.Handler ui;
    private int sortMode = 0; // 0=名称 1=大小 2=版本号
    private boolean selecting = false;
    private int selectAction = 0; // 0=卸载 1=冻结/解冻

    private boolean isDisabled(String pkg) {
        String out = execRoot("pm list packages -d");
        return out != null && out.contains("package:" + pkg);
    }

    private boolean freezeToggle(String pkg) {
        boolean disabled = isDisabled(pkg);
        String out = disabled ? execRoot("pm enable " + pkg) : execRoot("pm disable-user --user 0 " + pkg);
        boolean ok = out != null && (out.contains("new state") || out.contains("已") || out.contains("Success"));
        try {
            de.robv.android.xposed.XposedBridge.log("MTVIP: freeze(" + pkg + ") disabledBefore=" + disabled + " ok=" + ok);
        } catch (Throwable ignored) {
        }
        return ok;
    }
    private final java.util.Set<String> picked = new java.util.HashSet<String>();

    private String execRoot(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            p.waitFor();
            return sb.toString();
        } catch (Throwable t) {
            return "ERR " + t;
        }
    }
    private int mode = MODE_USER;

    static final class Item {
        String label, pkg, version, sortKey;
        long code, size;
        boolean system;
        Drawable icon;
    }

    private YgList(Activity a) {
        this.act = a;
    }

    static View build(final Activity a) {
        final YgList y = new YgList(a);
        return y.create();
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
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), dp(12), dp(12), dp(6));

        bar.addView(btn("‹", new View.OnClickListener() {
            public void onClick(View v) {
                try { act.onBackPressed(); } catch (Throwable ignored) { }
            }
        }), new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));

        search = new EditText(act);
        search.setSingleLine(true);
        search.setHint("搜索应用名 / 包名");
        search.setTextColor(0xFFEEEEEE);
        search.setHintTextColor(0xFF888888);
        bar.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams fw = new LinearLayout.LayoutParams(dp(62), ViewGroup.LayoutParams.WRAP_CONTENT);
        actions.addView(btn("用户", new View.OnClickListener() {
            public void onClick(View v) { mode = MODE_USER; apply(); }
        }), fw);
        actions.addView(btn("系统", new View.OnClickListener() {
            public void onClick(View v) { mode = MODE_SYSTEM; apply(); }
        }), new LinearLayout.LayoutParams(dp(62), ViewGroup.LayoutParams.WRAP_CONTENT));
        actions.addView(btn("全部", new View.OnClickListener() {
            public void onClick(View v) { mode = MODE_ALL; apply(); }
        }), new LinearLayout.LayoutParams(dp(62), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(bar);
        root.addView(hsv);

        final Button sortBtn = btn("排序:名称", new View.OnClickListener() {
            public void onClick(View v) {
                sortMode = (sortMode + 1) % 3;
                ((Button) v).setText(sortMode == 0 ? "排序:名称" : sortMode == 1 ? "排序:大小" : "排序:版本");
                apply();
            }
        });
        actions.addView(sortBtn, new LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button origBtn = btn("原版", new View.OnClickListener() {
            public void onClick(View v) {
                BYPASS_UNTIL = System.currentTimeMillis() + 300000L;
                toast("已切到原版列表（5 分钟内保持）");
                try { act.recreate(); } catch (Throwable t) { toast("请退出再进来一次"); }
            }
        });
        actions.addView(origBtn, new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));


        final Button selBtn = btn("卸载", new View.OnClickListener() {
            public void onClick(final View v) {
                if (!selecting) {
                    selecting = true;
                    selectAction = 0;
                    picked.clear();
                    ((Button) v).setText("执行");
                    toast("点选要卸载的应用，再点「执行」");
                    adapter.notifyDataSetChanged();
                    return;
                }
                if (picked.isEmpty()) {
                    selecting = false;
                    ((Button) v).setText("卸载");
                    adapter.notifyDataSetChanged();
                    return;
                }
                final String[] targets = picked.toArray(new String[0]);
                v.setEnabled(false);
                new Thread(new Runnable() {
                    public void run() {
                        int ok = 0, fail = 0;
                        for (String pkg : targets) {
                            boolean done;
                            if (selectAction == 1) {
                                done = freezeToggle(pkg);
                            } else {
                                String out = execRoot("pm uninstall " + pkg);
                                done = out != null && (out.contains("Success") || out.contains("成功"));
                            }
                            if (done) ok++; else fail++;
                            try {
                                de.robv.android.xposed.XposedBridge.log("MTVIP: uninstall(" + pkg + ") ok=" + done);
                            } catch (Throwable ignored) {
                            }
                        }
                        final String msg = (selectAction == 1 ? "冻结/解冻完成：成功 " : "卸载完成：成功 ") + ok + " · 失败 " + fail;
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                toast(msg);
                                ((Button) v).setText("卸载");
                                v.setEnabled(true);
                            }
                        });
                        selecting = false;
                        picked.clear();
                        load();
                    }
                }, "yg-uninstall").start();
            }
        });
        // 「卸载」已合并进详情弹窗（信息页），工具栏不再放

        final Button frzBtn = btn("冻结", new View.OnClickListener() {
            public void onClick(View v) {
                if (!selecting) {
                    selecting = true;
                    selectAction = 1;
                    picked.clear();
                    ((Button) v).setText("执行");
                    toast("点选要冻结/解冻的应用，再点「执行」");
                    adapter.notifyDataSetChanged();
                    return;
                }
                if (picked.isEmpty()) {
                    selecting = false;
                    ((Button) v).setText("冻结");
                    adapter.notifyDataSetChanged();
                    return;
                }
                final String[] targets = picked.toArray(new String[0]);
                v.setEnabled(false);
                new Thread(new Runnable() {
                    public void run() {
                        int ok = 0, fail = 0;
                        for (String pkg : targets) {
                            if (freezeToggle(pkg)) ok++; else fail++;
                        }
                        final String msg = "冻结/解冻完成：成功 " + ok + " · 失败 " + fail;
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                toast(msg);
                                ((Button) v).setText("冻结");
                                v.setEnabled(true);
                            }
                        });
                        selecting = false;
                        picked.clear();
                        load();
                    }
                }, "yg-freeze").start();
            }
        });
        // 「冻结」已合并进详情弹窗（信息页），工具栏不再放
        status = new TextView(act);
        status.setTextColor(0xFFAAAAAA);
        status.setPadding(dp(12), 0, dp(12), dp(6));
        status.setText("正在枚举应用…");
        root.addView(status);

        list = new ListView(act);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Item it = shown.get(pos);
                if (selecting) {
                    if (picked.contains(it.pkg)) picked.remove(it.pkg); else picked.add(it.pkg);
                    toast("已选 " + picked.size() + " 个");
                    adapter.notifyDataSetChanged();
                    return;
                }
                Intent li = act.getPackageManager().getLaunchIntentForPackage(it.pkg);
                if (li == null) { toast("没有启动入口"); return; }
                try { act.startActivity(li); } catch (Throwable t) { toast("启动失败: " + t); }
            }
        });
        list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                detail(shown.get(pos));
                return true;
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { apply(); }
            public void afterTextChanged(Editable s) {}
        });

        ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            public void run() {
                load();
                ui.post(new Runnable() { public void run() { apply(); } });
            }
        }, "yg-applist").start();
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

    private void load() {
        PackageManager pm = act.getPackageManager();
        List<PackageInfo> packs = pm.getInstalledPackages(0);
        List<Item> tmp = new ArrayList<Item>();
        int seen = 0;
        for (PackageInfo pi : packs) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null) continue;
            Item it = new Item();
            it.pkg = pi.packageName;
            it.label = String.valueOf(ai.loadLabel(pm));
            it.version = pi.versionName == null ? "" : pi.versionName;
            it.code = pi.getLongVersionCode();
            it.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            try { it.size = new File(ai.sourceDir).length(); } catch (Throwable ignored) { it.size = 0; }
            it.icon = null;   // 图标放到第二遍再加载，先把列表显示出来
            it.sortKey = it.label.toLowerCase();
            tmp.add(it);
            // 每 25 个刷一次界面，避免长时间白屏「正在枚举应用…」
            synchronized (all) { all.clear(); all.addAll(tmp); }
            if (++seen % 25 == 0 && ui != null) {
                ui.post(new Runnable() { public void run() { apply(); } });
            }
        }
        Collections.sort(tmp, new Comparator<Item>() {
            public int compare(Item a, Item b) { return a.sortKey.compareTo(b.sortKey); }
        });
        synchronized (all) {
            all.clear();
            all.addAll(tmp);
        }
        // 第二遍：分批补图标（loadIcon 才是真正慢的那一步）
        int k = 0;
        for (Item it : tmp) {
            try {
                ApplicationInfo ai2 = pm.getApplicationInfo(it.pkg, 0);
                it.icon = ai2.loadIcon(pm);
            } catch (Throwable ignored) {
            }
            if (++k % 20 == 0 && ui != null) {
                ui.post(new Runnable() { public void run() { adapter.notifyDataSetChanged(); } });
            }
        }
    }

    /** 把搜索命中的片段标成黄色 */
    private CharSequence highlight(String text) {
        String q = search == null ? "" : search.getText().toString().trim();
        if (q.length() == 0 || text == null) return text;
        try {
            int i = text.toLowerCase().indexOf(q.toLowerCase());
            if (i < 0) return text;
            android.text.SpannableString sp = new android.text.SpannableString(text);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFD54F), i, i + q.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return sp;
        } catch (Throwable t) {
            return text;
        }
    }

    private void apply() {
        String q = search.getText().toString().trim().toLowerCase();
        shown.clear();
        synchronized (all) {
            for (Item it : all) {
                if (mode == MODE_USER && it.system) continue;
                if (mode == MODE_SYSTEM && !it.system) continue;
                if (q.length() > 0 && !(it.sortKey.contains(q) || it.pkg.toLowerCase().contains(q))) continue;
                shown.add(it);
            }
        }
        java.util.Collections.sort(shown, new java.util.Comparator<Item>() {
            public int compare(Item a, Item b) {
                if (sortMode == 1) return Long.compare(b.size, a.size);
                if (sortMode == 2) return Long.compare(b.code, a.code);
                return a.sortKey.compareTo(b.sortKey);
            }
        });
        adapter.notifyDataSetChanged();
        try { if (list != null) list.setSelection(0); } catch (Throwable ignored) { }
        if (status != null) status.setText("共 " + all.size() + " 个应用 · 当前显示 " + shown.size()
                + " · 排序:" + (sortMode == 0 ? "名称" : sortMode == 1 ? "大小" : "版本") + "（YG 列表）");
    }

    private void detail(final Item it) {
        String size = it.size > 0 ? String.format("%.2f MB", it.size / 1048576.0) : "未知";
        // A1：弹窗里每行可点 —— 包名/版本/大小/类型复制，APK 路径尝试跳文件浏览器
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        String apkPath = "";
        long uid = -1;
        try {
            ApplicationInfo ai = act.getPackageManager().getApplicationInfo(it.pkg, 0);
            apkPath = ai.sourceDir == null ? "" : ai.sourceDir;
            uid = ai.uid;
        } catch (Throwable ignored) {
        }
        if (apkPath.length() > 0) {
            rowLink(box, "APK 路径", apkPath);
        }
        rowLink(box, "数据目录", "/data/data/" + it.pkg);
        rowLink(box, "外部数据", "/sdcard/Android/data/" + it.pkg);
        rowCopy(box, "包名", it.pkg, false);
        rowCopy(box, "版本", it.version + " (" + it.code + ")", false);
        rowCopy(box, "大小", size, false);
        rowCopy(box, "类型", it.system ? "系统应用" : "用户应用", false);
        if (uid >= 0) rowCopy(box, "UID", String.valueOf(uid), false);
        new AlertDialog.Builder(act)
                .setTitle(it.label)
                .setView(box)
                .setPositiveButton("启动", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        Intent li = act.getPackageManager().getLaunchIntentForPackage(it.pkg);
                        if (li != null) act.startActivity(li);
                    }
                })
                .setNeutralButton("卸载", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        new Thread(new Runnable() {
                            public void run() {
                                String out = execRoot("pm uninstall " + it.pkg);
                                final boolean okDone = out != null && (out.contains("Success") || out.contains("成功"));
                                act.runOnUiThread(new Runnable() {
                                    public void run() {
                                        toast(okDone ? "已卸载 " + it.pkg : "卸载失败：看 /sdcard/MT2/mtvip.log");
                                        if (okDone) load();
                                    }
                                });
                            }
                        }, "yg-uninstall-one").start();
                    }
                })

                .setNegativeButton("冻结/解冻", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        new Thread(new Runnable() {
                            public void run() {
                                final boolean okDone = freezeToggle(it.pkg);
                                act.runOnUiThread(new Runnable() {
                                    public void run() {
                                        toast(okDone ? "已切换冻结状态 " + it.pkg : "操作失败：看 /sdcard/MT2/mtvip.log");
                                        if (okDone) load();
                                    }
                                });
                            }
                        }, "yg-freeze-one").start();
                    }
                })
                .show();
    }

    /** 一行路径：点一下用 MT 打开所在目录，打不开就复制路径 */
    private void rowLink(LinearLayout parent, String label, final String path) {
        TextView row = new TextView(act);
        row.setTextSize(13);
        row.setTextColor(0xFF8AB4F8);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setText(label + "： " + path + "  ↗");
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!jumpToFile(path)) {
                    ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("path", path));
                    toast("打不开目录，已复制路径");
                }
            }
        });
        parent.addView(row);
    }

    /** 一行「标签: 值」，点一下复制；isPath=true 时先试跳 MT 文件浏览器，失败再复制 */
    private void rowCopy(LinearLayout parent, String label, final String value, final boolean isPath) {
        TextView row = new TextView(act);
        row.setTextSize(13);
        row.setTextColor(0xFFDDDDDD);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setText(label + "： " + value);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isPath && jumpToFile(value)) return;
                ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("value", value));
                toast("已复制 " + value);
            }
        });
        parent.addView(row);
    }

    /** 用 MT 打开路径所在目录；打不开返回 false 让调用方退回复制 */
    private boolean jumpToFile(String path) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.parse("file://" + path), "resource/folder");
            i.setPackage("bin.mt.plus");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density);
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout row;
            if (convert == null) {
                row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                ImageView iv = new ImageView(act);
                iv.setTag("icon");
                row.addView(iv, new LinearLayout.LayoutParams(dp(46), dp(46)));
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(12), 0, 0, 0);
                TextView t1 = new TextView(act);
                t1.setTag("label");
                t1.setTextSize(15);
                t1.setTextColor(0xFFEEEEEE);
                TextView t2 = new TextView(act);
                t2.setTag("sub");
                t2.setTextSize(11);
                t2.setTextColor(0xFF9A9A9A);
                col.addView(t1);
                col.addView(t2);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                row = (LinearLayout) convert;
            }
            Item it = shown.get(pos);
            ImageView iv = (ImageView) row.findViewWithTag("icon");
            if (it.icon != null) iv.setImageDrawable(it.icon);
            ((TextView) row.findViewWithTag("label")).setText(highlight(it.label));
            String size = it.size > 0 ? String.format("%.1fMB", it.size / 1048576.0) : "-";
            ((TextView) row.findViewWithTag("sub")).setText(it.pkg + "  ·  " + it.version + " (" + it.code + ")  ·  " + size);
            return row;
        }
    }
}
