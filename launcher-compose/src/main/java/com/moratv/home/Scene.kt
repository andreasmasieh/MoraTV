package com.moratv.home

import android.content.Context
import android.os.Environment
import java.io.File

/** One XGIMI Wall scene, stored on the projector as sNN.mp4 (+ sNN.jpg poster). */
internal class Scene(
    val id: String,
    val name: String,
    val accent: Int,
    /** How far to lift the picture (fraction of screen height) so the subject sits above the dock. */
    val lift: Float,
    val zoom: Float,
) {
    var video: File? = null
    var poster: File? = null

    fun liftFor(enabled: Boolean): Float = if (enabled) lift else 0f
    fun zoomFor(enabled: Boolean): Float = if (enabled) zoom else 1f

    companion object {
        fun all(): Array<Scene> = arrayOf(
            Scene("s11", "Mars Base", 0xFFFFB36B.toInt(), 0.122f, 1.06f),
            Scene("s01", "Starry Sky", 0xFFA9BCFF.toInt(), 0f, 1f),
            Scene("s02", "Rain on Glass", 0xFFA9E0CC.toInt(), 0f, 1f),
            Scene("s03", "Sleeping Cat", 0xFFFFCF8A.toInt(), 0f, 1f),
            Scene("s04", "Starry Sky II", 0xFFC2B3FF.toInt(), 0f, 1f),
            Scene("s05", "Palm Beach", 0xFF5FE0D0.toInt(), 0f, 1f),
            Scene("s06", "Lakeside Camping", 0xFFFFC27A.toInt(), 0f, 1f),
            Scene("s07", "Above the Clouds", 0xFFFFB89A.toInt(), 0f, 1f),
            Scene("s08", "Underwater", 0xFF7FF6FF.toInt(), 0f, 1f),
            Scene("s10", "Ocean Waves", 0xFF8FD8FF.toInt(), 0f, 1f),
        )

        fun dirs(c: Context): List<File> {
            val d = ArrayList<File>()
            d.add(File(Environment.getExternalStorageDirectory(), "MoraTV/scenes"))
            val own = c.getExternalFilesDir("scenes")
            if (own != null) d.add(own)
            d.add(File(c.filesDir, "scenes"))
            return d
        }

        /** Every known scene, with files attached where they exist on disk. */
        fun scan(c: Context): List<Scene> {
            val out = ArrayList<Scene>()
            val dirs = dirs(c)
            for (s in all()) {
                for (dir in dirs) {
                    val v = File(dir, "${s.id}.mp4")
                    if (v.canRead() && v.length() > 1000) {
                        s.video = v
                        val p = File(dir, "${s.id}.jpg")
                        s.poster = if (p.canRead()) p else null
                        break
                    }
                }
                out.add(s)
            }
            return out
        }

        /** Scenes that have a video and are switched on, Mars first. */
        fun rotation(c: Context): List<Scene> {
            val p = U.prefs(c)
            val off = (p.getString(U.P_SCENES_OFF, "") ?: "").split(",").toSet()
            val out = ArrayList<Scene>()
            for (s in scan(c)) {
                if (s.video != null && !off.contains(s.id)) out.add(s)
            }
            if (out.isEmpty()) {
                for (s in scan(c)) if (s.video != null) out.add(s)
            }
            return out
        }
    }
}
