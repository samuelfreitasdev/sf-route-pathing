package br.com.sf.route.app.speed

import br.com.sf.route.app.config.Solvers
import br.com.sf.route.core.speed.CalibrationService
import br.com.sf.route.core.speed.SpeedAdjustable
import br.com.sf.route.core.speed.SpeedRepository
import br.com.sf.route.repository.JooqSpeedRepository
import io.github.oshai.kotlinlogging.KotlinLogging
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

/** Loads the newest learned speeds at start, and those published later by other instances. */
class CalibrationRunner(
	private val calibrations: CalibrationService,
) : SmartLifecycle {
	private var scope: CoroutineScope? = null

	override fun start() {
		scope =
			CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope ->
				scope.launch {
					while (true) {
						try {
							calibrations.refresh()
						} catch (e: CancellationException) {
							throw e
						} catch (e: Exception) {
							logger.warn { "could not load the learned speeds: ${e.javaClass.simpleName}" }
						}
						delay(10.seconds)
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
class CalibrationConfig {
	@Bean
	fun speedRepository(db: DSLContext): SpeedRepository = JooqSpeedRepository(db)

	@Bean
	fun calibrationService(
		speeds: SpeedRepository,
		solvers: Solvers,
	) = CalibrationService(speeds, solvers.byName.values.filterIsInstance<SpeedAdjustable>())

	@Bean
	fun calibrationRunner(calibrations: CalibrationService) = CalibrationRunner(calibrations)
}
