package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.vision.BodyPart

/** Per-joint range over a free-movement recording. */
data class JointRom(val id: String, val min: Float, val max: Float, val samples: Int) {
    val rom get() = max - min
}

/**
 * "Free movement" sessions: the patient does any movement, the app records every joint angle of the
 * chosen part, then summarises per-joint min / max / ROM. No Android imports: JVM-tested.
 */
object FreeMovement {
    const val DEFAULT_TITLE = "Free movement"
    const val DEFAULT_TITLE_TR = "Serbest hareket"
    /** Saved angle trace rate limit. */
    const val MAX_HZ = 10
    /** Chooser body-part list: same as Track (Auto, Hand L/R, Arm L/R, Leg L/R, Full body). */
    val PARTS = BodyPart.SELECTABLE

    /** Movement name typed by the therapist; empty -> "Free movement". */
    fun title(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: DEFAULT_TITLE

    /** Per-joint min / max / ROM over [series], in series column order; joints never measured are left out. */
    fun romSummary(series: AngleSeries): List<JointRom> = series.values.mapNotNull { (id, col) ->
        val v = col.filterNotNull().filter { it.isFinite() }
        if (v.isEmpty()) null else JointRom(id, v.min(), v.max(), v.size)
    }

    /**
     * Keeps at most [maxHz] rows per second: time is cut into 1000/[maxHz] ms buckets and the first row of each bucket
     * is kept. Columns stay aligned with the kept timestamps.
     */
    fun downsample(series: AngleSeries, maxHz: Int = MAX_HZ): AngleSeries {
        require(maxHz > 0)
        val bucketMs = 1000L / maxHz
        val keep = ArrayList<Int>()
        var lastBucket = Long.MIN_VALUE
        series.tMs.forEachIndexed { i, t ->
            val b = Math.floorDiv(t, bucketMs)
            if (b != lastBucket) { keep += i; lastBucket = b }
        }
        if (keep.size == series.tMs.size) return series
        return AngleSeries(keep.map { series.tMs[it] }, series.values.mapValues { (_, c) -> keep.map { c.getOrNull(it) } })
    }

    /**
     * Builds the saved session: ROM per joint from the full-rate [series] (stored as captures), the trace downsampled
     * to ≤ 10 Hz, and the timeline Start · Marks · Stop · Saved. [marksMs] are relative to the start.
     */
    fun build(
        id: String, patientId: String, part: BodyPart, name: String?, startTime: Long, durationMs: Long,
        series: AngleSeries, marksMs: List<Long>, labels: Map<String, String> = emptyMap(),
        zeroOffsets: Map<String, Float> = emptyMap(), fistValues: Map<String, Float> = emptyMap(),
    ): Session {
        val title = title(name)
        val rom = romSummary(series)
        return Session(
            id = id, patientId = patientId, bodyPart = part, kind = SessionKind.FREE_MOVEMENT, title = title,
            startTime = startTime, durationMs = durationMs,
            captures = rom.map { JointCapture(it.id, labels[it.id] ?: it.id, passed = true, romMin = it.min, romMax = it.max) },
            events = timeline(title, part, durationMs, marksMs) + SessionEvent(durationMs, "SAVED", "Saved for $patientId"),
            series = downsample(series),
            zeroOffsets = zeroOffsets, fistValues = fistValues,
        )
    }

    /** Start, numbered marks, Stop (marks outside 0..duration are clamped). */
    fun timeline(title: String, part: BodyPart, durationMs: Long, marksMs: List<Long>): List<SessionEvent> =
        listOf(SessionEvent(0, "START", "Started · $title (${part.label})")) +
            marksMs.sorted().mapIndexed { i, t -> SessionEvent(t.coerceIn(0, durationMs), "MARK", "Mark ${i + 1}") } +
            SessionEvent(durationMs, "STOP", "Stopped")
}
