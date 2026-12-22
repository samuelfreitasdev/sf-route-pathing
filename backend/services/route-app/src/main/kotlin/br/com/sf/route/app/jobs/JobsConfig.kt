package br.com.sf.route.app.jobs

import br.com.sf.route.app.config.RouteProperties
import br.com.sf.route.app.config.Solvers
import br.com.sf.route.app.config.solveListener
import br.com.sf.route.core.ComputationLimiter
import br.com.sf.route.core.RouteService
import br.com.sf.route.core.job.JobListener
import br.com.sf.route.core.job.JobService
import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.job.JobWorker
import br.com.sf.route.core.job.RouteJobQueue
import br.com.sf.route.core.job.RouteJobRepository
import br.com.sf.route.core.plan.RoutePlanRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.springframework.context.SmartLifecycle
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.hours
import kotlin.time.toKotlinDuration

private val logger = KotlinLogging.logger {}

/** Runs the workers and the periodic sweep while the application is up. */
class JobRunner(
	private val worker: JobWorker,
	private val jobs: RouteJobRepository,
	private val properties: RouteProperties,
	private val queued: AtomicLong,
) : SmartLifecycle {
	private var scope: CoroutineScope? = null

	override fun start() {
		scope =
			CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope ->
				repeat(properties.jobs.workers) { scope.launch { worker.work() } }
				scope.launch {
					while (true) {
						try {
							worker.sweep()
							queued.set(jobs.countQueued())
						} catch (e: CancellationException) {
							throw e
						} catch (e: Exception) {
							logger.warn(e) { "sweep failed" }
						}
						delay(properties.jobs.sweepEvery.toKotlinDuration())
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
class JobsConfig {
	@Bean
	fun jobService(
		jobs: RouteJobRepository,
		queue: RouteJobQueue,
		properties: RouteProperties,
	) = JobService(jobs, queue, properties.jobs.maxQueued)

	@Bean
	fun jobRunner(
		jobs: RouteJobRepository,
		queue: RouteJobQueue,
		plans: RoutePlanRepository,
		solvers: Solvers,
		properties: RouteProperties,
		registry: MeterRegistry,
	): JobRunner {
		// jobs have their own slots, so they never take those of the callers who are waiting
		val workers = properties.jobs.workers.coerceAtLeast(1)
		val routes =
			RouteService(
				solvers.byName,
				properties.defaultSolver,
				ComputationLimiter(workers, workers, 1.hours),
				solveListener(registry),
			)
		val listener =
			JobListener { status: JobStatus, waited ->
				registry.counter("route.jobs.ended", "status", status.name.lowercase()).increment()
				registry.timer("route.jobs.wait").record(waited)
			}
		val worker = JobWorker(jobs, queue, routes, plans, listener = listener)
		val queued = AtomicLong()
		Gauge.builder("route.jobs.queued") { queued.get() }.strongReference(true).register(registry)
		return JobRunner(worker, jobs, properties, queued)
	}
}
