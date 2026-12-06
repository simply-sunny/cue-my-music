package mix.cuemymusic.client.rave

import kotlin.math.abs

/**
 * Offset-aware synchronization math for Rave playback.
 * Computes target playback position from a reference timestamp, elapsed time, and shared speed,
 * and decides between no-op, bounded tempo nudge, and explicit hard resync.
 */
object RaveSyncMath {
    const val SOFT_TOLERANCE_SECONDS = 0.025
    const val HARD_RESYNC_SECONDS = 0.35
    const val MAX_TEMPO_NUDGE = 0.04f

    enum class CorrectionAction { NONE, NUDGE, HARD_RESYNC }

    data class CorrectionPlan(
        val action: CorrectionAction,
        val targetSeconds: Double,
        val driftSeconds: Double,
        val tempoFactor: Float,
    )

    fun computeTargetPosition(
        positionAtRef: Double,
        refHostTimeMs: Long,
        localTimeMs: Long,
        hostClockOffsetMs: Long,
        playing: Boolean,
        speed: Float,
        durationSeconds: Double,
    ): Double {
        if (!playing) return clampDuration(positionAtRef, durationSeconds)
        val estimatedHostNowMs = localTimeMs + hostClockOffsetMs
        val elapsedSec = ((estimatedHostNowMs - refHostTimeMs).coerceAtLeast(0L)) / 1000.0
        val raw = positionAtRef + elapsedSec * speed.toDouble()
        return clampDuration(raw, durationSeconds)
    }

    fun planCorrection(
        localPositionSeconds: Double,
        targetSeconds: Double,
        playing: Boolean,
    ): CorrectionPlan {
        val drift = targetSeconds - localPositionSeconds
        val absDrift = abs(drift)
        if (!playing) {
            return if (absDrift > SOFT_TOLERANCE_SECONDS) {
                CorrectionPlan(CorrectionAction.HARD_RESYNC, targetSeconds, drift, 1.0f)
            } else {
                CorrectionPlan(CorrectionAction.NONE, targetSeconds, drift, 1.0f)
            }
        }
        return when {
            absDrift <= SOFT_TOLERANCE_SECONDS ->
                CorrectionPlan(CorrectionAction.NONE, targetSeconds, drift, 1.0f)
            absDrift <= HARD_RESYNC_SECONDS -> {
                val nudge = (drift * 0.15).toFloat().coerceIn(-MAX_TEMPO_NUDGE, MAX_TEMPO_NUDGE)
                CorrectionPlan(CorrectionAction.NUDGE, targetSeconds, drift, 1.0f + nudge)
            }
            else ->
                CorrectionPlan(CorrectionAction.HARD_RESYNC, targetSeconds, drift, 1.0f)
        }
    }

    fun updateClockOffset(
        currentOffsetMs: Long?,
        t1LocalSendMs: Long,
        t2HostRecvMs: Long,
        t3HostSendMs: Long,
        t4LocalRecvMs: Long,
    ): Long {
        val rtt = (t4LocalRecvMs - t1LocalSendMs) - (t3HostSendMs - t2HostRecvMs)
        val sampleOffset = ((t2HostRecvMs - t1LocalSendMs) + (t3HostSendMs - t4LocalRecvMs)) / 2L
        if (currentOffsetMs == null) return sampleOffset
        // Ignore outlier spikes when RTT is unusually high compared to normal jitter
        return if (rtt > 1500L) currentOffsetMs else ((currentOffsetMs * 3L + sampleOffset) / 4L)
    }

    private fun clampDuration(pos: Double, durationSeconds: Double): Double {
        if (pos < 0.0) return 0.0
        if (!durationSeconds.isNaN() && durationSeconds > 0.0) {
            return pos.coerceAtMost(durationSeconds)
        }
        return pos
    }
}
