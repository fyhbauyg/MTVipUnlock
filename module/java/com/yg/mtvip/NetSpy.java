package com.yg.mtvip;

import java.net.URL;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Logs MT's outbound HTTP calls so server-side checks can be located and rewritten. */
public final class NetSpy {

    private static final String TAG = "MTVIP";

    private NetSpy() {
    }

    public static void install(ClassLoader cl) {
        int n = 0;
        n += hookUrlConn(cl, "com.android.okhttp.internal.huc.HttpURLConnectionImpl");
        n += hookUrlConn(cl, "com.android.okhttp.internal.huc.DelegatingHttpsURLConnection");
        n += hookApache(cl);
        n += hookWebView(cl);
        n += hookOkHttp(cl);
        n += hookTrust(cl);
        XposedBridge.log(TAG + ": net spy installed on " + n + " classes");
    }

    private static int hookUrlConn(ClassLoader cl, String className) {
        try {
            Class<?> c = Class.forName(className, false, cl);
            XposedBridge.hookAllMethods(c, "getInputStream", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        Object conn = p.thisObject;
                        Object u = XposedHelpers.callMethod(conn, "getURL");
                        Object code = null;
                        try {
                            code = XposedHelpers.callMethod(conn, "getResponseCode");
                        } catch (Throwable ignored) {
                        }
                        String url = u == null ? "?" : u.toString();
                        XposedBridge.log(TAG + ": HTTP " + url + " -> " + code);
                        if (!interesting(url)) return;
                        Object res = p.getResult();
                        if (!(res instanceof java.io.InputStream)) return;
                        byte[] all = readAll((java.io.InputStream) res, 65536);
                        p.setResult(new java.io.ByteArrayInputStream(all));
                        XposedBridge.log(TAG + ": BODY " + url + " :: " + preview(all));
                    } catch (Throwable ignored) {
                    }
                }
            });
            return 1;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** MT may render server pages in a WebView; that traffic never touches HttpURLConnection. */
    private static int hookWebView(ClassLoader cl) {
        int n = 0;
        String[] classes = new String[]{"android.webkit.WebView"};
        for (String cn : classes) {
            try {
                Class<?> c = Class.forName(cn, false, cl);
                final Class<?> urlCls = Class.forName("java.lang.String", false, cl);
                XposedBridge.hookAllMethods(c, "loadUrl", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            for (Object a : p.args) {
                                if (a instanceof String) {
                                    String s = (String) a;
                                    if (s.startsWith("http")) {
                                        XposedBridge.log(TAG + ": WEBVIEW " + s);
                                    }
                                    break;
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
                n++;
            } catch (Throwable ignored) {
            }
        }
        return n;
    }

    /** Some MT pages may use okhttp instead of HttpURLConnection. */
    private static int hookOkHttp(ClassLoader cl) {
        int n = 0;
        try {
            Class<?> client = Class.forName("okhttp3.OkHttpClient", false, cl);
            XposedBridge.hookAllMethods(client, "newCall", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        Object req = p.args.length > 0 ? p.args[0] : null;
                        Object url = req == null ? null : XposedHelpers.callMethod(req, "url");
                        XposedBridge.log(TAG + ": OKHTTP " + (url == null ? "?" : url.toString()));
                    } catch (Throwable ignored) {
                    }
                }
            });
            n++;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> chain = Class.forName("okhttp3.internal.http.RealInterceptorChain", false, cl);
            XposedBridge.hookAllMethods(chain, "proceed", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        Object req = null;
                        for (Object a : p.args) {
                            if (a != null && a.getClass().getName().startsWith("okhttp3.Request")) {
                                req = a;
                                break;
                            }
                        }
                        Object url = req == null ? null : XposedHelpers.callMethod(req, "url");
                        if (url != null) XposedBridge.log(TAG + ": OKHTTP(chain) " + url);
                    } catch (Throwable ignored) {
                    }
                }
            });
            n++;
        } catch (Throwable ignored) {
        }
        return n;
    }

    /** 让 MT 接受本机自签证书：本地服务器接管 hub.mt.cc 的前提 */
    private static int hookTrust(ClassLoader cl) {
        int n = 0;
        try {
            Class<?> tm = Class.forName("javax.net.ssl.X509TrustManager", false, cl);
            XposedBridge.hookAllMethods(tm, "checkServerTrusted", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": TLS trust bypass (checkServerTrusted)");
                    p.setResult(null);
                }
            });
            n++;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> hv = Class.forName("javax.net.ssl.HostnameVerifier", false, cl);
            XposedBridge.hookAllMethods(hv, "verify", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    p.setResult(Boolean.TRUE);
                }
            });
            n++;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> hvu = Class.forName("javax.net.ssl.HttpsURLConnection", false, cl);
            XposedBridge.hookAllMethods(hvu, "setDefaultHostnameVerifier", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    p.setResult(null);
                }
            });
            n++;
        } catch (Throwable ignored) {
        }
        return n;
    }

    private static boolean interesting(String url) {
        if (url == null) return false;
        return url.contains("mt2.cn") || url.contains("mt-protect") || url.contains("/api/")
                || url.contains("bin.mt") || url.contains("mt.plus");
    }

    private static byte[] readAll(java.io.InputStream in, int cap) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
            if (bo.size() >= cap) break;
        }
        return bo.toByteArray();
    }

    private static String preview(byte[] b) {
        try {
            String s = new String(b, "UTF-8").replace('\n', ' ').replace('\r', ' ');
            return s.length() > 500 ? s.substring(0, 500) : s;
        } catch (Throwable t) {
            return "<" + b.length + " bytes>";
        }
    }

    private static int hookApache(ClassLoader cl) {
        int n = 0;
        String[] classes = new String[]{
                "org.apache.http.impl.client.AbstractHttpClient",
                "org.apache.http.impl.client.DefaultHttpClient",
                "org.apache.http.impl.execchain.MainClientExec"
        };
        for (String cn : classes) {
            try {
                Class<?> c = Class.forName(cn, false, cl);
                XposedBridge.hookAllMethods(c, "execute", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            StringBuilder sb = new StringBuilder();
                            for (Object a : p.args) {
                                if (a != null) sb.append(a.getClass().getSimpleName()).append(':').append(a).append(' ');
                            }
                            String s = sb.toString();
                            if (s.length() > 300) s = s.substring(0, 300);
                            XposedBridge.log(TAG + ": HTTP(apache) " + s);
                        } catch (Throwable ignored) {
                        }
                    }
                });
                n++;
            } catch (Throwable ignored) {
            }
        }
        return n;
    }
}
