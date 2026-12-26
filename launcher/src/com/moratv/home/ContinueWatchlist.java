package com.moratv.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the rows Nuvio publishes for the Android TV home screen (its channels and its Continue
 * Watching list) through the system TV provider, and turns them into hero-wall items.
 */
final class ContinueWatchlist {
    private static final String TAG = "MoraTVNuvio";
    /** Spacing used for apps that only publish an ordered Continue Watching list. */
    private static final long ORDER_STEP_MS = 24L * 60 * 60 * 1000;
    /** Three or more "watch times" this close are a bulk list write, not real view times. */
    private static final long BATCH_SPAN_MS = 5L * 60 * 1000;

    static final class Item {
        String pkg, title, episode, desc, longDesc, poster, thumb, logo, intentUri, channel;
        String genre, rating, year, contentRating;
        String type, imdbId, posterTall, runtime, trailerKey;
        long tmdbId;
        long durationMs, positionMs, engaged;
        float posterAspect;
        boolean watchNext;

        boolean isNuvio() { return U.NUVIO.equals(pkg); }

        /** Wide backdrop art for the full-screen hero (landscape thumb before the portrait poster). */
        String art() {
            if (!TextUtils.isEmpty(thumb)) return thumb;
            if (!TextUtils.isEmpty(poster)) return poster;
            if (!TextUtils.isEmpty(posterTall)) return posterTall;
            return logo;
        }

        /** Art for card rows (grid items). */
        String cardArt() {
            if (!TextUtils.isEmpty(thumb)) return thumb;
            if (!TextUtils.isEmpty(poster)) return poster;
            if (!TextUtils.isEmpty(posterTall)) return posterTall;
            return logo;
        }

        String key() { return pkg + "|" + title + "|" + episode; }

        String meta() {
            List<String> parts = new ArrayList<>();
            if (!TextUtils.isEmpty(year)) parts.add(year);
            if (!TextUtils.isEmpty(genre)) parts.add(genre);
            if (durationMs > 60000) parts.add(duration(durationMs));
            else if (!TextUtils.isEmpty(runtime)) parts.add(runtime);
            if (!TextUtils.isEmpty(contentRating)) parts.add(contentRating);
            if (!TextUtils.isEmpty(rating)) parts.add(rating);
            return TextUtils.join("  ·  ", parts);
        }

        float progress() {
            if (durationMs <= 0 || positionMs <= 0) return 0f;
            return Math.min(1f, positionMs / (float) durationMs);
        }
    }

    static final class Result {
        final List<Item> picks = new ArrayList<>();
        final List<Item> continueWatching = new ArrayList<>();
        int nuvioPicks, nuvioContinue, otherPicks;
        String error;
        final Set<String> channels = new HashSet<>();
    }

    private ContinueWatchlist() {}

    static Result load(Context c, boolean fillFromOthers) {
        Result r = new Result();
        Map<Long, String> channelNames = new HashMap<>();
        Cursor ch = null;
        try {
            ch = c.getContentResolver().query(TvContract.Channels.CONTENT_URI,
                    new String[] {TvContract.Channels._ID, TvContract.Channels.COLUMN_DISPLAY_NAME}, null, null, null);
            if (ch != null) while (ch.moveToNext()) channelNames.put(ch.getLong(0), ch.getString(1));
        } catch (Throwable t) {
            Log.w(TAG, "channels", t);
        } finally {
            if (ch != null) ch.close();
        }

        List<Item> nuvio = new ArrayList<>(), others = new ArrayList<>();
        List<Item> appContinue = new ArrayList<>();
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(TvContract.PreviewPrograms.CONTENT_URI, null, null, null, null);
            if (cur != null) {
                while (cur.moveToNext()) {
                    Item it = read(cur, false);
                    if (it == null || TextUtils.isEmpty(it.art())) continue;
                    long cid = getLong(cur, "channel_id");
                    it.channel = channelNames.get(cid);
                    if (it.channel != null) r.channels.add(it.channel);
                    if (it.isNuvio()) nuvio.add(it); else others.add(it);
                    String channel = it.channel == null ? "" : it.channel.toLowerCase(Locale.ROOT);
                    if (it.pkg != null && (channel.contains("continue") || channel.contains("watching")
                            || channel.contains("play next"))) {
                        it.engaged = getLong(cur, "last_engagement_time_utc_millis");
                        appContinue.add(it);
                    }
                }
            }
        } catch (SecurityException se) {
            r.error = "permission";
            Log.w(TAG, "preview programs: no permission", se);
        } catch (Throwable t) {
            r.error = t.getClass().getSimpleName();
            Log.w(TAG, "preview programs", t);
        } finally {
            if (cur != null) cur.close();
        }

        SharedPreferences prefs = U.prefs(c);
        boolean cwEnabled = prefs.getBoolean(U.P_HERO_FILL, true);

        List<Item> nuvioNext = new ArrayList<>(), otherNext = new ArrayList<>();
        try {
            cur = c.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI, null, null, null, null);
            if (cur != null) {
                while (cur.moveToNext()) {
                    Item it = read(cur, true);
                    if (it == null) continue;
                    if (TextUtils.isEmpty(it.pkg) && it.intentUri != null) {
                        String intent = it.intentUri.toLowerCase(Locale.ROOT);
                        if (intent.contains("stremio")) it.pkg = "com.stremio.one";
                        else if (intent.contains("nuvio")) it.pkg = U.NUVIO;
                        else if (intent.contains("wetv") || intent.contains("qqlive")) it.pkg = "com.ktcp.osvideo";
                    }

                    if (!cwAppEnabled(prefs, it.pkg)) continue;
                    it.engaged = getLong(cur, "last_engagement_time_utc_millis");
                    if (it.isNuvio()) nuvioNext.add(it); else otherNext.add(it);
                }
            }
        } catch (SecurityException se) {
            if (r.error == null) r.error = "permission";
        } catch (Throwable t) {
            Log.w(TAG, "watch next", t);
        } finally {
            if (cur != null) cur.close();
        }

        r.nuvioContinue = nuvioNext.size();

        dedupe(nuvio);
        r.picks.addAll(nuvio);
        r.nuvioPicks = nuvio.size();

        if (cwEnabled) {
            List<Item> allNext = new ArrayList<>();
            allNext.addAll(nuvioNext);
            allNext.addAll(otherNext);
            Set<String> have = new HashSet<>();
            for (Item it : allNext) have.add(titleKey(it));

            // Timestamped rows per app, used both as anchors and to spot bulk-written histories.
            Map<String, List<Long>> stamps = new HashMap<>();
            for (Item it : allNext) {
                if (it.pkg != null && it.engaged > 0) {
                    List<Long> ts = stamps.get(it.pkg);
                    if (ts == null) stamps.put(it.pkg, ts = new ArrayList<>());
                    ts.add(it.engaged);
                }
            }
            Map<String, Long> anchors = new HashMap<>();
            Set<String> batched = new HashSet<>();
            for (Map.Entry<String, List<Long>> e : stamps.entrySet()) {
                List<Long> ts = e.getValue();
                Collections.sort(ts, Collections.reverseOrder());
                anchors.put(e.getKey(), ts.get(0));
                for (int i = 0; i + 2 < ts.size(); i++) {
                    if (ts.get(i) - ts.get(i + 2) <= BATCH_SPAN_MS) {
                        batched.add(e.getKey());
                        break;
                    }
                }
            }
            // An app that wrote all its rows at once only tells us their order, not real view
            // times. Space them back from its latest view so they mix with the other apps.
            for (String pkg : batched) {
                List<Item> appItems = new ArrayList<>();
                for (Item it : allNext) if (pkg.equals(it.pkg)) appItems.add(it);
                Collections.sort(appItems, (a, b) -> Long.compare(b.engaged, a.engaged));
                long anchor = anchors.get(pkg);
                for (int i = 0; i < appItems.size(); i++) {
                    appItems.get(i).engaged = Math.max(1L, anchor - i * ORDER_STEP_MS);
                }
            }

            Map<String, Integer> previewRank = new HashMap<>();
            for (Item it : appContinue) {
                if (!cwAppEnabled(prefs, it.pkg)) continue;
                String pkg = it.pkg == null ? "" : it.pkg;
                int rank = previewRank.containsKey(pkg) ? previewRank.get(pkg) : 0;
                previewRank.put(pkg, rank + 1);
                if (it.engaged <= 0) {
                    Long anchor = anchors.get(pkg);
                    if (anchor == null || anchor <= 0) {
                        long last = lastUsed(prefs, pkg);
                        if (last > 0) {
                            anchor = last;
                            anchors.put(pkg, last);
                        }
                    }
                    if (anchor != null && anchor > 0) {
                        it.engaged = Math.max(1L, anchor - (long) rank * ORDER_STEP_MS);
                    }
                }
                // Watch Next entries carry real engagement time; prefer them over the app's preview copy.
                if (!have.add(titleKey(it))) continue;
                allNext.add(it);
            }

            // Most recently watched first.
            Collections.sort(allNext, (a, b) -> Long.compare(b.engaged, a.engaged));
            dedupe(allNext);
            r.continueWatching.addAll(allNext);
        }
        if (fillFromOthers) {
            if (r.picks.size() < 6) {
                dedupe(others);
                for (Item it : others) {
                    if (r.picks.size() >= 24) break;
                    r.picks.add(it);
                    r.otherPicks++;
                }
            }
        }
        return r;
    }

    private static void dedupe(List<Item> list) {
        Set<String> seen = new HashSet<>();
        List<Item> out = new ArrayList<>();
        for (Item it : list) if (seen.add(it.key())) out.add(it);
        list.clear();
        list.addAll(out);
    }

    private static String titleKey(Item it) {
        return (it.pkg == null ? "" : it.pkg.toLowerCase(Locale.ROOT)) + "|"
                + (it.title == null ? "" : it.title.trim().toLowerCase(Locale.ROOT));
    }

    /** Last time the user opened this app from MoraTV (package aliases included). */
    private static long lastUsed(SharedPreferences prefs, String pkg) {
        if (TextUtils.isEmpty(pkg)) return 0;
        long last = prefs.getLong("last_" + pkg, 0);
        String p = pkg.toLowerCase(Locale.ROOT);
        String[] aliases = p.contains("stremio")
                ? new String[] {"com.stremio.one", "com.stremio.app", "com.stremio.stremio"}
                : p.contains("nuvio") ? new String[] {U.NUVIO, "com.nuvio.tv"} : null;
        if (aliases != null) {
            for (String a : aliases) {
                long t = prefs.getLong("last_" + a, 0);
                if (t > last) last = t;
            }
        }
        return last;
    }

    /** Whether an app is enabled in the Continue Watch List (default on, matching Settings). */
    private static boolean cwAppEnabled(SharedPreferences prefs, String pkg) {
        if (TextUtils.isEmpty(pkg)) return true;
        String key = "cw_app_" + pkg;
        if (prefs.contains(key)) return prefs.getBoolean(key, true);
        String p = pkg.toLowerCase(Locale.ROOT);
        String[] aliases = p.contains("stremio")
                ? new String[] {"com.stremio.one", "com.stremio.app", "com.stremio.stremio"}
                : p.contains("nuvio") ? new String[] {U.NUVIO, "com.nuvio.tv"} : null;
        if (aliases != null) {
            for (String a : aliases) {
                if (prefs.contains("cw_app_" + a)) return prefs.getBoolean("cw_app_" + a, true);
            }
        }
        return true;
    }

    private static Item read(Cursor c, boolean watchNext) {
        Item it = new Item();
        it.watchNext = watchNext;
        it.pkg = get(c, "package_name");
        it.title = get(c, "title");
        if (TextUtils.isEmpty(it.title)) return null;
        String ep = get(c, "episode_title");
        String sn = get(c, "season_display_number"), en = get(c, "episode_display_number");
        if (!TextUtils.isEmpty(sn) && !TextUtils.isEmpty(en)) {
            it.episode = "S" + sn + " E" + en + (TextUtils.isEmpty(ep) ? "" : "  " + ep);
        } else {
            it.episode = ep;
        }
        it.desc = get(c, "short_description");
        it.longDesc = get(c, "long_description");
        it.poster = get(c, "poster_art_uri");
        it.thumb = get(c, "thumbnail_uri");
        it.logo = get(c, "logo_uri");
        it.intentUri = get(c, "intent_uri");
        if (TextUtils.isEmpty(it.pkg) && !TextUtils.isEmpty(it.intentUri)) {
            try {
                Intent parsed = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME);
                if (parsed.getPackage() != null) {
                    it.pkg = parsed.getPackage();
                } else if (parsed.getComponent() != null) {
                    it.pkg = parsed.getComponent().getPackageName();
                }
            } catch (Throwable ignored) {}
        }
        it.durationMs = getLong(c, "duration_millis");
        it.positionMs = getLong(c, "last_playback_position_millis");
        it.posterAspect = getLong(c, "poster_art_aspect_ratio");
        String rd = get(c, "release_date");
        if (rd != null && rd.length() >= 4) it.year = rd.substring(0, 4);
        String g = get(c, "canonical_genre");
        if (!TextUtils.isEmpty(g)) {
            try {
                String[] gs = TvContract.Programs.Genres.decode(g);
                List<String> nice = new ArrayList<>();
                for (String s : gs) {
                    if (nice.size() >= 2) break;
                    String t = s.replace('_', ' ').toLowerCase(Locale.ROOT);
                    if (t.isEmpty()) continue;
                    nice.add(Character.toUpperCase(t.charAt(0)) + t.substring(1));
                }
                it.genre = TextUtils.join(", ", nice);
            } catch (Throwable ignored) {}
        }
        String cr = get(c, "content_rating");
        if (!TextUtils.isEmpty(cr)) {
            String last = cr.substring(cr.lastIndexOf('/') + 1);
            int us = last.lastIndexOf('_');
            it.contentRating = us >= 0 ? last.substring(us + 1) : last;
            if (it.contentRating.contains(",")) it.contentRating = null;
        }
        String rv = get(c, "review_rating");
        if (!TextUtils.isEmpty(rv)) {
            long style = getLong(c, "review_rating_style");
            // 0 = stars, 1 = thumbs, 2 = percentage
            if (style == 2) it.rating = rv + "%";
            else if (style == 0) it.rating = "★ " + rv;
        }
        return it;
    }

    private static String get(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0) return null;
        try { return c.getString(i); } catch (Throwable t) { return null; }
    }

    private static long getLong(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0) return 0;
        try { return c.isNull(i) ? 0 : c.getLong(i); } catch (Throwable t) { return 0; }
    }

    static String duration(long ms) {
        long m = ms / 60000;
        if (m < 60) return m + "m";
        return (m / 60) + "h " + (m % 60) + "m";
    }

    /** Open the title in its app (Nuvio), falling back to just opening the app. */
    static boolean open(Context c, Item it) {
        if (it != null && it.imdbId != null) return Streaming.open(c, it);
        if (it != null && !TextUtils.isEmpty(it.intentUri)) {
            try {
                Intent i = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME);
                if (i.getPackage() == null && i.getComponent() == null && it.pkg != null) {
                    // Keep plain links inside the app that published them.
                    Intent probe = new Intent(i).setPackage(it.pkg);
                    if (!c.getPackageManager().queryIntentActivities(probe, 0).isEmpty()) i = probe;
                }
                if (Apps.start(c, i)) {
                    Apps.noteLaunch(c, it.pkg);
                    return true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "open", t);
            }
            try {
                Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse(it.intentUri));
                if (it.pkg != null) v.setPackage(it.pkg);
                if (Apps.start(c, v)) return true;
            } catch (Throwable ignored) {}
        }
        return Apps.launchPackage(c, it != null && it.pkg != null ? it.pkg : U.NUVIO);
    }
}
