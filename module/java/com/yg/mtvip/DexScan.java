package com.yg.mtvip;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 从 APK 的 classes*.dex 里枚举类名，供“按特征找门类”使用（不依赖混淆名）。 */
public final class DexScan {

    private DexScan() {
    }

    public static List<String> classNames(String apkPath) {
        List<String> out = new ArrayList<String>();
        try {
            ZipFile zf = new ZipFile(apkPath);
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (!n.startsWith("classes") || !n.endsWith(".dex")) continue;
                byte[] buf = readAll(zf.getInputStream(e));
                parseDex(buf, out);
            }
            zf.close();
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private static int u4(byte[] d, int off) {
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8) | ((d[off + 2] & 0xFF) << 16) | ((d[off + 3] & 0xFF) << 24);
    }

    private static String str(byte[] d, int stringIdsOff, int idx) {
        int dataOff = u4(d, stringIdsOff + idx * 4);
        // MUTF-8: 先读 uleb128 长度
        int p = dataOff;
        int len = 0, shift = 0;
        while (true) {
            int b = d[p++] & 0xFF;
            len |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        StringBuilder sb = new StringBuilder(len);
        while (p < d.length) {
            int b = d[p] & 0xFF;
            if (b == 0) break;
            if (b < 0x80) { sb.append((char) b); p++; }
            else if ((b & 0xE0) == 0xC0) { sb.append((char) (((b & 0x1F) << 6) | (d[p + 1] & 0x3F))); p += 2; }
            else { sb.append((char) (((b & 0x0F) << 12) | ((d[p + 1] & 0x3F) << 6) | (d[p + 2] & 0x3F))); p += 3; }
        }
        return sb.toString();
    }

    private static void parseDex(byte[] d, List<String> out) {
        try {
            if (d.length < 0x70) return;
            int stringIdsSize = u4(d, 0x38), stringIdsOff = u4(d, 0x3C);
            int typeIdsSize = u4(d, 0x40), typeIdsOff = u4(d, 0x44);
            int classDefsSize = u4(d, 0x60), classDefsOff = u4(d, 0x64);
            for (int i = 0; i < classDefsSize; i++) {
                int cdOff = classDefsOff + i * 32;
                if (cdOff + 4 > d.length) break;
                int classIdx = u4(d, cdOff);
                if (classIdx < 0 || classIdx >= typeIdsSize) continue;
                int descIdx = u4(d, typeIdsOff + classIdx * 4);
                if (descIdx < 0 || descIdx >= stringIdsSize) continue;
                String desc = str(d, stringIdsOff, descIdx);   // Lcom/foo/Bar;
                if (desc.length() < 3 || desc.charAt(0) != 'L') continue;
                String name = desc.substring(1, desc.length() - 1).replace('/', '.');
                out.add(name);
            }
        } catch (Throwable ignored) {
        }
    }
}
