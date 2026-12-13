package com.yg.mtvip;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.OutputStream;

/** 日志页：模块平时不写文件，点「拉取日志」才让 MT 进程把内存缓冲导出到 /sdcard/MTVip/dump.log */
public class LogActivity extends Activity {
    private static final String DUMP = "/sdcard/MTVip/dump.log";
    private TextView body;
    private String cache = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101014);

        String ver = "?";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable ignored) { }

        TextView title = new TextView(this);
        title.setText("MTVIP 日志  v" + ver);
        title.setTextSize(17);
        title.setTextColor(Color.WHITE);
        title.setPadding(dp(16), dp(16), dp(16), dp(6));
        root.addView(title);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(dp(8), 0, dp(8), 0);
        row1.addView(btn("拉取日志", new View.OnClickListener() { public void onClick(View v) { fetch(); } }));
        row1.addView(btn("复制", new View.OnClickListener() { public void onClick(View v) { copyAll(); } }));
        row1.addView(btn("去授权", new View.OnClickListener() { public void onClick(View v) { grant(); } }));
        root.addView(row1, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(dp(8), 0, dp(8), dp(6));
        row2.addView(btn("导出日志文件…", new View.OnClickListener() { public void onClick(View v) { exportDoc(); } }));
        root.addView(row2, new LinearLayout.LayoutParams(-1, -2));

        body = new TextView(this);
        body.setTextSize(10);
        body.setTextColor(0xFFCCCCCC);
        body.setTextIsSelectable(true);
        body.setPadding(dp(12), dp(4), dp(12), dp(12));
        body.setText("模块平时不写任何日志文件。\n\n先打开 MT 管理器用一下（VIP 相关操作），再回到这里点「拉取日志」。");
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
        if (!hasAllFiles()) {
            Toast.makeText(this, "需要「所有文件访问权限」才能取到日志，马上打开授权页", Toast.LENGTH_LONG).show();
            root.postDelayed(new Runnable() { public void run() { grant(); } }, 1500);
        }
    }

    /** 让 MT 进程把内存里的日志缓冲 dump 出来，再读回来显示 */
    private void fetch() {
        if (!hasAllFiles()) {
            Toast.makeText(this, "没有「所有文件访问权限」，取不到日志。先授权…", Toast.LENGTH_LONG).show();
            grant();
            return;
        }
        try {
            // 写标记文件，MT 下次 onResume 时把内存日志 dump 出来（切到 MT 再回来即可）
            java.io.File dir = new java.io.File("/sdcard/MTVip");
            if (!dir.exists()) dir.mkdirs();
            java.io.FileWriter w = new java.io.FileWriter(new java.io.File(MTVipModule.PULL_MARK), false);
            w.write(String.valueOf(System.currentTimeMillis()));
            w.close();
            Toast.makeText(this, "正在从 MT 取日志（2 秒）…", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "发送失败: " + t, Toast.LENGTH_LONG).show();
        }
        body.postDelayed(new Runnable() { public void run() {
            load();
            if (!new java.io.File(DUMP).exists()) {
                body.setText("没取到日志。请确认：\n\n1) 已授予「所有文件访问权限」；\n2) MT 管理器正在运行（先打开一次 MT）；\n3) 本模块在 LSPosed 里已启用并勾选了 MT。\n\n然后回 MT 里操作一下，再点「拉取日志」。");
            }
        } }, 3000);
    }

    private Button btn(String t, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(t);
        x.setTextSize(12);
        x.setMinWidth(0);
        x.setMinimumWidth(0);
        x.setPadding(dp(6), 0, dp(6), 0);
        x.setOnClickListener(l);
        return x;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private boolean hasAllFiles() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) return android.os.Environment.isExternalStorageManager();
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    private String read() {
        StringBuilder sb = new StringBuilder();
        try {
            BufferedReader r = new BufferedReader(new FileReader(DUMP));
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            r.close();
        } catch (Throwable t) {
            sb.append("还没有取到日志。\n\n步骤：先在 MT 里做一次操作，再回本页点「拉取日志」。\n(").append(t).append(")");
        }
        return sb.toString();
    }

    private void load() {
        cache = read();
        String[] lines = cache.split("\n");
        int from = Math.max(0, lines.length - 400);
        StringBuilder tail = new StringBuilder();
        for (int i = from; i < lines.length; i++) tail.append(lines[i]).append('\n');
        body.setText(tail.length() == 0 ? "(空)" : tail.toString());
    }

    private void copyAll() {
        try {
            if (cache.length() == 0) cache = read();
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("mtvip", cache));
            Toast.makeText(this, "已复制 " + cache.length() + " 字符", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "复制失败: " + t, Toast.LENGTH_SHORT).show();
        }
    }

    private void grant() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
            catch (Throwable t2) { Toast.makeText(this, "打开设置失败: " + t2, Toast.LENGTH_LONG).show(); }
        }
    }

    private void exportDoc() {
        try {
            if (cache.length() == 0) cache = read();
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, "mtvip.log");
            startActivityForResult(i, 1001);
        } catch (Throwable t) {
            Toast.makeText(this, "打开保存对话框失败: " + t, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 1001 || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            OutputStream os = getContentResolver().openOutputStream(data.getData());
            os.write((cache.length() == 0 ? read() : cache).getBytes("UTF-8"));
            os.close();
            Toast.makeText(this, "已导出", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "导出失败: " + t, Toast.LENGTH_LONG).show();
        }
    }
}