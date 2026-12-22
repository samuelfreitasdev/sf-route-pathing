package br.com.sf.route.performance

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

/**
 * Calls at a fixed rate, whether or not the earlier calls have been answered. Real users do not wait for each other: a
 * test that does would slow down with the server and hide the problem.
 */
suspend fun atRate(
	perSecond: Int,
	duration: Duration,
	call: suspend (Int) -> Sample,
): List<Sample> =
	coroutineScope {
		val total = (perSecond * duration.inWholeMilliseconds / 1000).toInt()
		val start = TimeSource.Monotonic.markNow()
		(0 until total)
			.map { index ->
				delay((index * 1_000_000_000L / perSecond).nanoseconds - start.elapsedNow())
				async { call(index) }
			}.awaitAll()
	}
