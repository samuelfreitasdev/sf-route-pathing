package br.com.sf.route.core.track

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

private val logger = KotlinLogging.logger {}

/** Puts completed recordings on the roads, one at a time. */
class TrackMatching(
	private val tracks: TrackRepository,
	private val matcher: MapMatcher,
	private val stale: Duration = 10.minutes,
	private val listener: (TrackStatus) -> Unit = {},
) {
	/** False when there was nothing to do. */
	suspend fun matchNext(): Boolean {
		val track = tracks.claim(Instant.now().minus(stale.toJavaDuration())) ?: return false
		try {
			val accepted = tracks.points(track.id).filter { it.rejected == null }
			val jumps = TrackRules.jumps(accepted)
			if (jumps.isNotEmpty()) tracks.reject(track.id, jumps, "impossible-jump")
			val skip = jumps.toHashSet()
			val good = accepted.filter { it.sequence !in skip }
			if (good.size < 2) {
				finish(track, "there are not enough good positions")
			} else {
				tracks.matched(track.id, matcher.match(good, track.vehicle))
				listener(TrackStatus.MATCHED)
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			// only the kind of failure: the message may quote positions
			logger.warn { "could not match track ${track.id}: ${e.javaClass.simpleName}" }
			finish(track, "the positions could not be put on the roads of the map")
		}
		return true
	}

	private suspend fun finish(
		track: Track,
		error: String,
	) {
		tracks.failed(track.id, error)
		listener(TrackStatus.FAILED)
	}
}
