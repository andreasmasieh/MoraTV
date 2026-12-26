package com.moratv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Stremio-style catalog addons installed by manifest URL. */
final class Addons {
    private static final String TAG = "MoraTVAddons";
    static final String PREF = "addons_json";

    static final class Catalog {
        String type;
        String id;
        String name;
        boolean enabled = true;

        /** Home-row key for this one category of an addon. */
        String rowKey(String addonId) { return "addoncat:" + addonId + "|" + type + "|" + id; }
        JSONObject toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("type", type); o.put("id", id); o.put("name", name); o.put("enabled", enabled);
                return o;
            } catch (Throwable t) { return new JSONObject(); }
        }
        static Catalog fromJson(JSONObject o) {
            Catalog c = new Catalog();
            c.type = o.optString("type", "movie");
            c.id = o.optString("id", "");
            c.name = o.optString("name", c.id);
            c.enabled = o.optBoolean("enabled", true);
            return c;
        }
    }

    static final class Addon {
        String url;
        String name;
        String id;
        boolean enabled = true;
        final List<Catalog> catalogs = new ArrayList<Catalog>();

        String rowKey() { return "addon:" + id; }

        /** Row keys for every category of this addon, in manifest order. */
        java.util.List<String> catalogRowKeys() {
            java.util.List<String> out = new java.util.ArrayList<String>();
            for (Catalog c : catalogs) out.add(c.rowKey(id));
            return out;
        }

        /**
         * Title for this category's own home row. Catalogs often repeat a name across
         * types (Latest movies and Latest series), so disambiguate those with the type.
         */
        String catalogTitle(Catalog cat) {
            int same = 0;
            for (Catalog c : catalogs) if (cat.name != null && cat.name.equals(c.name)) same++;
            return same > 1 ? cat.name + " · " + typeLabel(cat.type) : cat.name;
        }

        JSONObject toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("url", url); o.put("name", name); o.put("id", id); o.put("enabled", enabled);
                JSONArray a = new JSONArray();
                for (Catalog c : catalogs) a.put(c.toJson());
                o.put("catalogs", a);
                return o;
            } catch (Throwable t) { return new JSONObject(); }
        }
        static Addon fromJson(JSONObject o) {
            Addon a = new Addon();
            a.url = o.optString("url", "");
            a.name = o.optString("name", a.url);
            a.id = o.optString("id", a.url);
            a.enabled = o.optBoolean("enabled", true);
            JSONArray arr = o.optJSONArray("catalogs");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                JSONObject co = arr.optJSONObject(i);
                if (co != null) a.catalogs.add(Catalog.fromJson(co));
            }
            return a;
        }
    }

    private Addons() {}

    static List<Addon> load(Context c) {
        List<Addon> out = new ArrayList<Addon>();
        String raw = U.prefs(c).getString(PREF, "[]");
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(Addon.fromJson(o));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    static void save(Context c, List<Addon> list) {
        JSONArray a = new JSONArray();
        for (Addon ad : list) a.put(ad.toJson());
        U.prefs(c).edit().putString(PREF, a.toString()).apply();
    }

    static Addon find(Context c, String id) {
        for (Addon a : load(c)) if (id.equals(a.id)) return a;
        return null;
    }

    static Addon installFromManifestUrl(Context c, String manifestUrl) throws Exception {
        String url = normalize(manifestUrl);
        // A Stremio manifest is served from /manifest.json; the addon base path can be a 404.
        // Keep the normalized base for catalog routes, but fetch the canonical manifest URL.
        String body = get(manifestUrl(url));
        if (body == null) throw new Exception("Could not download manifest.json from the addon URL");
        JSONObject m = new JSONObject(body);
        Addon a = new Addon();
        a.url = url;
        a.name = m.optString("name", m.optString("id", url));
        a.id = m.optString("id", url);
        if (TextUtils.isEmpty(a.id)) a.id = url;
        a.enabled = true;
        JSONArray cats = m.optJSONArray("catalogs");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject co = cats.optJSONObject(i);
                if (co == null) continue;
                Catalog cat = new Catalog();
                cat.type = co.optString("type", "movie");
                cat.id = co.optString("id", "");
                cat.name = co.optString("name", cat.id);
                // Stremio sometimes has extra props in name
                if (TextUtils.isEmpty(cat.name)) cat.name = cat.type + " / " + cat.id;
                cat.enabled = true;
                if (!TextUtils.isEmpty(cat.id)) a.catalogs.add(cat);
            }
        }
        if (a.catalogs.isEmpty()) {
            Catalog cat = new Catalog(); cat.type = "movie"; cat.id = "top"; cat.name = "Top"; a.catalogs.add(cat);
        }

        List<Addon> list = load(c);
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(a.id) || list.get(i).url.equals(a.url)) { list.set(i, a); replaced = true; break; }
        }
        if (!replaced) list.add(a);
        save(c, list);
        return a;
    }

    static void remove(Context c, String id) {
        List<Addon> list = load(c);
        for (int i = list.size() - 1; i >= 0; i--) if (id.equals(list.get(i).id)) list.remove(i);
        save(c, list);
    }

    static String normalize(String url) {
        String u = url == null ? "" : url.trim();
        if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith("/manifest.json")) u = u.substring(0, u.length() - "/manifest.json".length());
        return u;
    }

    static String manifestUrl(String baseUrl) {
        return normalize(baseUrl) + "/manifest.json";
    }

    static String catalogUrl(Addon a, Catalog cat) {
        String base = normalize(a.url);
        return base + "/catalog/" + cat.type + "/" + cat.id + ".json";
    }

    static String typeLabel(String type) {
        if ("movie".equals(type)) return "Movies";
        if ("series".equals(type)) return "Series";
        if ("tv".equals(type)) return "TV";
        if ("channel".equals(type)) return "Channels";
        if (type == null || type.isEmpty()) return "Items";
        return Character.toUpperCase(type.charAt(0)) + type.substring(1);
    }

    /** Items of just this one category (its own home row). */
    static List<ContinueWatchlist.Item> fetchCatalogItems(Addon a, Catalog cat) {
        List<ContinueWatchlist.Item> items = new ArrayList<ContinueWatchlist.Item>();
        try {
            String body = get(catalogUrl(a, cat));
            if (body == null) return items;
            JSONObject o = new JSONObject(body);
            JSONArray metas = o.optJSONArray("metas");
            if (metas == null) return items;
            return parseMetas(metas, cat.type, a.name);
        } catch (Throwable t) {
            Log.w(TAG, "catalog " + a.name + "/" + cat.id, t);
            return items;
        }
    }

    static List<Streaming.Row> rows(Context c, Addon a) {
        List<Streaming.Row> out = new ArrayList<Streaming.Row>();
        if (a == null || !a.enabled) return out;
        for (Catalog cat : a.catalogs) {
            if (!cat.enabled) continue;
            List<ContinueWatchlist.Item> items = fetchCatalogItems(a, cat);
            if (!items.isEmpty()) out.add(new Streaming.Row(a.catalogTitle(cat), items));
        }
        return out;
    }

    private static List<ContinueWatchlist.Item> parseMetas(JSONArray metas, String type, String source) {
        List<ContinueWatchlist.Item> out = new ArrayList<ContinueWatchlist.Item>();
        for (int k = 0; k < metas.length(); k++) {
            JSONObject o = metas.optJSONObject(k);
            if (o == null) continue;
            ContinueWatchlist.Item it = new ContinueWatchlist.Item();
            it.pkg = U.NUVIO;
            it.type = type;
            it.imdbId = o.optString("imdb_id", o.optString("id", ""));
            if (it.imdbId.startsWith("tmdb:")) {
                try { it.tmdbId = Long.parseLong(it.imdbId.substring(5).trim()); } catch (Throwable ignored) {}
            }
            JSONArray trailers = o.optJSONArray("trailers");
            if (trailers != null && trailers.length() > 0) {
                JSONObject tr = trailers.optJSONObject(0);
                if (tr != null) it.trailerKey = tr.optString("source", null);
            }
            if (TextUtils.isEmpty(it.trailerKey)) {
                JSONArray tStreams = o.optJSONArray("trailerStreams");
                if (tStreams != null && tStreams.length() > 0) {
                    JSONObject ts = tStreams.optJSONObject(0);
                    if (ts != null) it.trailerKey = ts.optString("ytId", null);
                }
            }
            it.title = o.optString("name", "");
            if (TextUtils.isEmpty(it.title) || TextUtils.isEmpty(it.imdbId)) continue;
            it.desc = o.optString("description", null);
            it.posterTall = o.optString("poster", null);
            it.poster = o.optString("background", null);
            it.thumb = it.poster;
            it.logo = o.optString("logo", null);
            it.year = o.optString("releaseInfo", null);
            if (it.year != null && it.year.length() > 9) it.year = it.year.substring(0, 9);
            String r = o.optString("imdbRating", null);
            if (!TextUtils.isEmpty(r)) it.rating = "IMDb " + r;
            JSONArray g = o.optJSONArray("genres");
            if (g != null && g.length() > 0) {
                StringBuilder sb = new StringBuilder();
                for (int x = 0; x < Math.min(2, g.length()); x++) { if (x > 0) sb.append(", "); sb.append(g.optString(x)); }
                it.genre = sb.toString();
            }
            it.channel = source;
            out.add(it);
        }
        return out;
    }

    private static String get(String url) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(15000);
            con.setRequestProperty("User-Agent", "MoraTV/1.0 (Android TV)");
            if (con.getResponseCode() != 200) return null;
            InputStream in = con.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            in.close();
            return bo.toString("UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
