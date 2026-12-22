package br.com.sf.route.core.job

import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.solver.OverloadedException
import java.time.Clock
import java.util.UUID

/** What callers do with jobs: submit, follow and cancel. A source only sees its own. */
class JobService(
	private val jobs: RouteJobRepository,
	private val queue: RouteJobQueue,
	private val maxQueued: Int,
	private val clock: Clock = Clock.systemUTC(),
) {
	suspend fun submit(
		source: String,
		request: RouteRequest,
		solvers: List<String>,
	): RouteJob {
		if (jobs.countQueued() >= maxQueued) throw OverloadedException()
		val now = clock.instant()
		val job = RouteJob(UUID.randomUUID(), source, request, solvers, JobStatus.QUEUED, createdAt = now, updatedAt = now)
		jobs.create(job)
		queue.publish(job.id)
		return job
	}

	suspend fun find(
		source: String,
		id: UUID,
	): RouteJob? = jobs.find(id)?.takeIf { it.source == source }

	/** Null when there is no such job, false when it had already finished. */
	suspend fun cancel(
		source: String,
		id: UUID,
	): Boolean? {
		find(source, id) ?: return null
		return jobs.cancel(id)
	}
}
