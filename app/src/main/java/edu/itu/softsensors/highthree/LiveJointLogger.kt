package edu.itu.softsensors.highthree

import android.content.Context
import android.os.SystemClock
import android.util.Log
import edu.itu.softsensors.highthree.vision.AngleSnapshot
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.LiveJointLog
import edu.itu.softsensors.highthree.vision.TrackingFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Lab tool: while the Track screen is open ([trackOpen]) and a hand is measured, keeps one row per
 * [PERIOD_MS] for the last [MAX_ROWS] rows (~2 min) and rewrites `<external files>/live_joints.csv` once a second.
 * Pull with: adb shell cat /sdcard/Android/data/edu.itu.softsensors.highthree/files/live_joints.csv
 */
class LiveJointLogger(context: Context, scope: CoroutineScope) {
    private val file = File(context.getExternalFilesDir(null) ?: context.filesDir, "live_joints.csv")
    private val rows = ArrayDeque<String>()
    private var lastRowMono = 0L
    @Volatile private var dirty = false
    @Volatile var trackOpen = false

    init {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1000)
                if (dirty) flush()
            }
        }
    }

    /** Called from the hub for every processed frame (any thread). */
    fun offer(part: BodyPart?, frame: TrackingFrame, snap: AngleSnapshot) {
        if (!trackOpen || part == null || !part.isHand) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastRowMono < PERIOD_MS) return
        val hand = frame.hand(part.side!!) ?: return
        if (hand.landmarks.size < 21) return
        lastRowMono = now
        val line = try {
            LiveJointLog.row(System.currentTimeMillis(), now, part, hand, snap.channels, frame.imageWidth, frame.imageHeight)
        } catch (e: Exception) {
            Log.w("HT", "live joint row failed: ${e.message}"); return
        }
        synchronized(rows) {
            rows.addLast(line)
            while (rows.size > MAX_ROWS) rows.removeFirst()
        }
        dirty = true
    }

    private fun flush() {
        dirty = false
        val snapshot = synchronized(rows) { rows.toList() }
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write(LiveJointLog.header); w.write("\n")
                snapshot.forEach { w.write(it); w.write("\n") }
            }
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }.onFailure { Log.w("HT", "live_joints.csv write failed: ${it.message}") }
    }

    companion object {
        const val PERIOD_MS = 100L
        const val MAX_ROWS = 1200 // ~2 min at 10 rows/s
    }
}
