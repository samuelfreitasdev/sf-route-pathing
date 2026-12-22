package br.com.sf.route.app.tracks

import br.com.sf.route.app.config.Solvers
import br.com.sf.route.core.track.MapMatcher
import br.com.sf.route.core.track.TrackMatching
import br.com.sf.route.core.track.TrackRepository
import br.com.sf.route.core.track.TrackService
import br.com.sf.route.repository.JooqTrackRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jooq.DSLContext
import org.springframework.context.SmartLifecycle
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger {}

/** Looks for completed recordings while the application is up, when some solver can match them. */
class TrackRunner(
	private val matching: TrackMatching?,
) : SmartLifecycle {
	private var scope: CoroutineScope? = null

	override fun start() {
		scope =
			CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope ->
				val work = matching ?: return@also logger.warn { "no map: recordings are kept but not matched" }
				scope.launch {
					while (true) {
						try {
							if (!work.matchNext()) delay(1.seconds)
						} catch (e: CancellationException) {
							throw e
						} catch (e: Exception) {
							logger.warn { "could not look for recordings: ${e.javaClass.simpleName}" }
							delay(5.seconds)
						}
					}
				}
			}
	}

	override fun stop() {
		scope?.cancel()
		scope = null
	}

	override fun isRunning() = scope != null
}

@Configuration(proxyBeanMethods = false)
class TracksConfig {
	@Bean
	fun trackRepository(db: DSLContext): TrackRepository = JooqTrackRepository(db)

	@Bean
	fun trackService(
		tracks: TrackRepository,
		registry: MeterRegistry,
	) = TrackService(tracks, listener = { accepted, rejected ->
		registry.counter("route.tracks.points", "result", "accepted").increment(accepted.toDouble())
		rejected.forEach { (_, count) -> registry.counter("route.tracks.points", "result", "rejected").increment(count.toDouble()) }
	})

	@Bean
	fun trackRunner(
		tracks: TrackRepository,
		solvers: Solvers,
		registry: MeterRegistry,
	): TrackRunner {
		val matcher =
			solvers.byName.values
				.filterIsInstance<MapMatcher>()
				.firstOrNull()
		return TrackRunner(
			matcher?.let {
				TrackMatching(tracks, it) { status ->
					registry.counter("route.tracks.matched", "outcome", status.name.lowercase()).increment()
				}
			},
		)
	}
}
