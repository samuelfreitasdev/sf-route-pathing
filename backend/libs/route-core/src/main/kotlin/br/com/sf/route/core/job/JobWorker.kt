package br.com.sf.route.core.job

import br.com.sf.route.core.RouteService
import br.com.sf.route.core.plan.RoutePlan
import br.com.sf.route.core.plan.RoutePlanRepository
import br.com.sf.route.core.solver.OverloadedException
import br.com.sf.route.core.solver.RoutingException
import br.com.sf.route.core.solver.RoutingTimeoutException
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration

private val logger = KotlinLogging.logger {}

data class JobSettings(
	val lease: Duration = Duration.ofSeconds(30),
	val heartbeat: Duration = Duration.ofSeconds(2),
	val maxAttempts: Int = 3,
	/** A QUEUED job older than this is published again, in case the notice to the queue was lost. */
	val republishAfter: Duration = Duration.ofSeconds(30),
)

/** Told how each job ended and how long it waited, so the application can measure it. */
fun interface JobListener {
	fun ended(
		status: JobStatus,
		waited: Duration,
	)
}

class JobWorker(
	private val jobs: RouteJobRepository,
	private val queue: RouteJobQueue,
	private val routes: RouteService,
	private val plans: RoutePlanRepository,
	private val settings: JobSettings = JobSettings(),
	private val clock: Clock = Clock.systemUTC(),
	private val listener: JobListener = JobListener { _, _ -> },
) {
	/** Takes jobs one at a time until cancelled. Run one of these per wanted worker. */
	suspend fun work() {
		queue
			.consume()
			.retryWhen { cause, _ ->
				logger.warn(cause) { "the queue failed, trying again" }
				delay(1.seconds)
				true
			}.collect { delivery ->
				try {
					process(delivery.jobId)
					delivery.confirm()
				} catch (e: CancellationException) {
					throw e
				} catch (e: Exception) {
					// the job stays RUNNING: its lease expires and the sweep takes care of it
					logger.error(e) { "job ${delivery.jobId} could not be processed" }
				}
			}
	}

	suspend fun process(id: UUID) {
		val job = jobs.claim(id, leaseEnd()) ?: return
		val waited = Duration.between(job.createdAt, clock.instant())
		val status = compute(job)
		if (status != null) listener.ended(status, waited)
	}

	/** Computes while keeping the lease alive; a job cancelled meanwhile stops the computation. */
	private suspend fun compute(job: RouteJob): JobStatus? =
		coroutineScope {
			var status: JobStatus? = null
			val computation = launch { status = solve(job) }
			val heartbeat =
				launch {
					while (true) {
						delay(settings.heartbeat.toKotlinDuration())
						if (!jobs.renewLease(job.id, leaseEnd())) {
							computation.cancel()
							status = JobStatus.CANCELLED
							break
						}
					}
				}
			computation.join()
			heartbeat.cancel()
			status
		}

	private suspend fun solve(job: RouteJob): JobStatus? =
		try {
			val solved = routes.calculate(job.request, job.solvers)
			val saved =
				solved.map {
					RoutePlan(UUID.randomUUID(), job.source, it.solver, job.request, it.route, clock.instant())
				}
			saved.forEach { plans.save(it) }
			jobs.finish(job.id, JobStatus.DONE, saved.map { it.id }, null)
			JobStatus.DONE
		} catch (e: CancellationException) {
			throw e
		} catch (e: RoutingException) {
			// busy or slow may pass another time; anything else would fail again in the same way
			val passing = e is OverloadedException || e is RoutingTimeoutException
			if (passing) retryOrFail(job, e.message) else fail(job, e.message)
		} catch (e: Exception) {
			logger.error(e) { "job ${job.id} failed" }
			retryOrFail(job, "internal error")
		}

	private suspend fun retryOrFail(
		job: RouteJob,
		error: String?,
	): JobStatus? {
		if (job.attempts >= settings.maxAttempts) return fail(job, error)
		jobs.requeue(job.id)
		queue.publish(job.id)
		return null
	}

	private suspend fun fail(
		job: RouteJob,
		error: String?,
	): JobStatus {
		jobs.finish(job.id, JobStatus.FAILED, emptyList(), error)
		return JobStatus.FAILED
	}

	/** Recovers abandoned jobs and lost notices. Run periodically. */
	suspend fun sweep() {
		val now = clock.instant()
		jobs.expiredLeases(now).forEach { retryOrFail(it, "abandoned after ${it.attempts} attempts") }
		jobs.queuedSince(now.minus(settings.republishAfter)).forEach { queue.publish(it) }
	}

	private fun leaseEnd() = clock.instant().plus(settings.lease)
}
