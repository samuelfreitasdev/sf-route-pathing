package br.com.sf.route.core.speed

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val logger = KotlinLogging.logger {}

class NothingToCalibrateException : RuntimeException("no segment has enough passages to learn a speed")

class CalibrationService(
	private val speeds: SpeedRepository,
	private val solvers: List<SpeedAdjustable>,
) {
	private val applying = Mutex()

	/** The version the solvers are following, or null when they have not been told yet. */
	private var applied: Int? = null

	suspend fun publish(minSamples: Int): Calibration {
		require(minSamples >= 1) { "min samples must be at least 1" }
		val observations = speeds.observations()
		val learned = SpeedRules.aggregate(observations, minSamples)
		if (learned.isEmpty()) throw NothingToCalibrateException()
		val calibration = speeds.publish(learned, observations.size)
		refresh()
		return calibration
	}

	suspend fun versions(): List<Calibration> = speeds.versions()

	suspend fun delete(version: Int): Boolean = speeds.delete(version).also { if (it) refresh() }

	/** Brings the solvers to the newest version. Cheap when they are already there. */
	suspend fun refresh() =
		applying.withLock {
			val newest = speeds.versions().firstOrNull()?.version ?: 0
			if (newest != applied) {
				val learned = if (newest == 0) emptyList() else speeds.speeds(newest)
				val start = System.nanoTime()
				val found = solvers.sumOf { it.useSpeeds(newest, learned) }
				logger.info { "learned speeds version $newest: $found segments in ${(System.nanoTime() - start) / 1_000_000} ms" }
				applied = newest
			}
		}
}
