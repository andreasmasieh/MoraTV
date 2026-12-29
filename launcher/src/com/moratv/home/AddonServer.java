package com.moratv.home;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Enumeration;

/** Tiny local HTTP server for installing addon manifest URLs or entering the TMDB API key from a phone. */
final class AddonServer {
    interface Callback {
        void onInstalled(Addons.Addon addon);
        void onError(String msg);
    }

    interface TmdbCallback {
        void onSaved(String key);
        void onError(String msg);
    }

    private static final String TAG = "MoraTVAddonServer";
    private final Context app;
    private final boolean posterSource;
    private final Callback cb;
    private final TmdbCallback tmdbCb;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ServerSocket server;
    private Thread thread;
    private volatile boolean running;

    AddonServer(Context c, Callback cb) {
        this.app = c.getApplicationContext();
        this.posterSource = false;
        this.cb = cb;
        this.tmdbCb = null;
    }

    AddonServer(Context c, boolean posterSource, Callback cb) {
        this.app = c.getApplicationContext();
        this.posterSource = posterSource;
        this.cb = cb;
        this.tmdbCb = null;
    }

    AddonServer(Context c, TmdbCallback tmdbCb) {
        this.app = c.getApplicationContext();
        this.posterSource = false;
        this.cb = null;
        this.tmdbCb = tmdbCb;
    }

    synchronized String start() {
        if (running) return url();
        try {
            server = new ServerSocket(0);
            running = true;
            thread = new Thread(this::loop, "addon-server");
            thread.start();
            return url();
        } catch (Throwable t) {
            Log.w(TAG, "start", t);
            return null;
        }
    }

    synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Throwable ignored) {}
        server = null;
    }

    String url() {
        ServerSocket s = server;
        if (s == null) return null;
        return "http://" + ip() + ":" + s.getLocalPort() + "/";
    }

    private void loop() {
        while (running) {
            try {
                Socket sock = server.accept();
                handle(sock);
            } catch (Throwable t) {
                if (running) Log.w(TAG, "accept", t);
            }
        }
    }

    private void handle(final Socket sock) {
        U.IO.execute(() -> {
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
                String line = br.readLine();
                if (line == null) { sock.close(); return; }
                String[] parts = line.split(" ");
                String method = parts.length > 0 ? parts[0] : "GET";
                String path = parts.length > 1 ? parts[1] : "/";
                int contentLength = 0;
                String h;
                while ((h = br.readLine()) != null && h.length() > 0) {
                    String hl = h.toLowerCase();
                    if (hl.startsWith("content-length:")) {
                        try { contentLength = Integer.parseInt(h.substring(15).trim()); } catch (Throwable ignored) {}
                    }
                }
                String body = "";
                if (contentLength > 0) {
                    char[] buf = new char[contentLength];
                    int read = 0;
                    while (read < contentLength) {
                        int n = br.read(buf, read, contentLength - read);
                        if (n <= 0) break;
                        read += n;
                    }
                    body = new String(buf, 0, read);
                }

                if (tmdbCb != null) {
                    if ("POST".equalsIgnoreCase(method) && path.startsWith("/tmdb")) {
                        String key = param(body, "key").trim();
                        try {
                            U.prefs(app).edit().putString("tmdb_key", key).apply();
                            String msg = key.isEmpty()
                                    ? "<p class='ok'>TMDB API key cleared.</p>"
                                    : "<p class='ok'>TMDB API key saved.</p>";
                            respond(sock, 200, page("TMDB API key", msg + "<p>You can close this page and go back to your TV.</p>"));
                            main.post(() -> tmdbCb.onSaved(key));
                        } catch (Throwable t) {
                            respond(sock, 200, page("Error", "<p class='err'>" + esc(String.valueOf(t.getMessage())) + "</p><p><a href='/'>Try again</a></p>"));
                            final String msg = String.valueOf(t.getMessage());
                            main.post(() -> tmdbCb.onError(msg));
                        }
                    } else {
                        respond(sock, 200, page("TMDB API key", tmdbForm()));
                    }
                } else if ("POST".equalsIgnoreCase(method) && path.startsWith("/install")) {
                    String url = param(body, "url");
                    try {
                        final Addons.Addon addon = Addons.installFromManifestUrl(app, url, posterSource);
                        respond(sock, 200, page("Installed", "<p class='ok'>Installed: <b>" + esc(addon.name) + "</b></p><p>You can close this page and go back to your TV.</p>"));
                        main.post(() -> cb.onInstalled(addon));
                    } catch (Throwable t) {
                        respond(sock, 200, page("Error", "<p class='err'>" + esc(String.valueOf(t.getMessage())) + "</p><p><a href='/'>Try again</a></p>"));
                        final String msg = String.valueOf(t.getMessage());
                        main.post(() -> cb.onError(msg));
                    }
                } else {
                    respond(sock, 200, page(posterSource ? "Install poster source addon" : "Install addon", form(posterSource)));
                }
            } catch (Throwable t) {
                Log.w(TAG, "handle", t);
            } finally {
                try { sock.close(); } catch (Throwable ignored) {}
            }
        });
    }

    private static String param(String body, String key) {
        if (body == null) return "";
        String[] parts = body.split("&");
        for (String p : parts) {
            int eq = p.indexOf('=');
            if (eq < 0) continue;
            String k = dec(p.substring(0, eq));
            if (key.equals(k)) return dec(p.substring(eq + 1));
        }
        return "";
    }

    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Throwable t) { return s; }
    }

    private static void respond(Socket sock, int code, String html) throws Exception {
        byte[] bytes = html.getBytes("UTF-8");
        OutputStream os = sock.getOutputStream();
        String head = "HTTP/1.1 " + code + " OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n";
        os.write(head.getBytes("UTF-8"));
        os.write(bytes);
        os.flush();
    }

    private static String form(boolean posterSource) {
        String desc = posterSource ? "Paste a Stremio poster source addon manifest URL (JSON)." : "Paste a Stremio/Nuvio catalog addon manifest URL (JSON).";
        return "<p>" + desc + "</p>"
                + "<form method='post' action='/install'>"
                + "<input name='url' placeholder='https://example.com/manifest.json' autofocus />"
                + "<button type='submit'>Install</button>"
                + "</form>"
                + "<p class='hint'>Example: https://v3-cinemeta.strem.io/manifest.json</p>";
    }

    private static String tmdbForm() {
        return "<p>Paste your TMDB v3 API key to enable trailer previews and TMDB lists on MoraTV.</p>"
                + "<form method='post' action='/tmdb'>"
                + "<input name='key' placeholder='TMDB API key' autofocus />"
                + "<button type='submit'>Save key</button>"
                + "</form>"
                + "<p class='hint'>Get a free key from themoviedb.org &rarr; Settings &rarr; API. Submit empty to clear.</p>";
    }

    private static String page(String title, String body) {
        return "<!doctype html><html><head><meta charset='utf-8'/><meta name='viewport' content='width=device-width,initial-scale=1'/>"
                + "<title>" + esc(title) + "</title>"
                + "<style>body{font-family:system-ui,-apple-system,sans-serif;background:#111318;color:#f4f5f7;max-width:720px;margin:40px auto;padding:0 16px}"
                + "input{width:100%;padding:14px;border-radius:10px;border:1px solid #444;background:#1b1e24;color:#fff;font-size:16px;box-sizing:border-box}"
                + "button{margin-top:12px;padding:14px 18px;border-radius:10px;border:0;background:#f2c94c;color:#111;font-size:16px;font-weight:700}"
                + ".ok{color:#8ef0a8}.err{color:#ff8f8f}.hint{color:#aaa;font-size:14px;word-break:break-all}a{color:#f2c94c}</style></head>"
                + "<body><h2>" + esc(title) + "</h2>" + body + "</body></html>";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }

    private static String ip() {
        try {
            for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces(); en.hasMoreElements();) {
                NetworkInterface ni = en.nextElement();
                for (Enumeration<InetAddress> a = ni.getInetAddresses(); a.hasMoreElements();) {
                    InetAddress addr = a.nextElement();
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) return addr.getHostAddress();
                }
            }
        } catch (Throwable ignored) {}
        return "127.0.0.1";
    }
}
