package br.com.sf.route.core

import br.com.sf.route.core.job.Delivery
import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.job.RouteJob
import br.com.sf.route.core.job.RouteJobQueue
import br.com.sf.route.core.job.RouteJobRepository
import br.com.sf.route.core.plan.RoutePlan
import br.com.sf.route.core.plan.RoutePlanRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class InMemoryQueue : RouteJobQueue {
	private val channel = Channel<UUID>(Channel.UNLIMITED)

	override suspend fun publish(jobId: UUID) = channel.send(jobId)

	override fun consume(): Flow<Delivery> =
		flow {
			while (true) {
				val id = channel.receive()
				emit(
					object : Delivery {
						override val jobId = id

						override suspend fun confirm() = Unit

						override suspend fun giveBack() = publish(id)
					},
				)
			}
		}
}

class InMemoryJobs : RouteJobRepository {
	private val jobs = ConcurrentHashMap<UUID, RouteJob>()
	private val leases = ConcurrentHashMap<UUID, Instant>()

	override suspend fun create(job: RouteJob) {
		jobs[job.id] = job
	}

	override suspend fun find(id: UUID) = jobs[id]

	override suspend fun countQueued() = jobs.values.count { it.status == JobStatus.QUEUED }.toLong()

	override suspend fun claim(
		id: UUID,
		leaseUntil: Instant,
	): RouteJob? =
		change(id, JobStatus.QUEUED) { it.copy(status = JobStatus.RUNNING, attempts = it.attempts + 1) }
			?.also { leases[id] = leaseUntil }

	override suspend fun renewLease(
		id: UUID,
		leaseUntil: Instant,
	): Boolean = (jobs[id]?.status == JobStatus.RUNNING).also { if (it) leases[id] = leaseUntil }

	override suspend fun finish(
		id: UUID,
		status: JobStatus,
		planIds: List<UUID>,
		error: String?,
	) {
		change(id, JobStatus.RUNNING) { it.copy(status = status, planIds = planIds, error = error) }
	}

	override suspend fun requeue(id: UUID) {
		change(id, JobStatus.RUNNING) { it.copy(status = JobStatus.QUEUED) }
	}

	override suspend fun cancel(id: UUID): Boolean =
		change(id, JobStatus.QUEUED, JobStatus.RUNNING) { it.copy(status = JobStatus.CANCELLED) } != null

	override suspend fun expiredLeases(now: Instant) = jobs.values.filter { it.status == JobStatus.RUNNING && leases.getValue(it.id) < now }

	override suspend fun queuedSince(before: Instant) =
		jobs.values.filter { it.status == JobStatus.QUEUED && it.updatedAt < before }.map { it.id }

	@Synchronized
	private fun change(
		id: UUID,
		vararg from: JobStatus,
		change: (RouteJob) -> RouteJob,
	): RouteJob? {
		val job = jobs[id]?.takeIf { it.status in from } ?: return null
		return change(job).also { jobs[id] = it }
	}
}

class InMemoryPlans : RoutePlanRepository {
	val plans = ConcurrentHashMap<UUID, RoutePlan>()

	override suspend fun save(plan: RoutePlan) {
		plans[plan.id] = plan
	}

	override suspend fun find(
		source: String,
		id: UUID,
	) = plans[id]?.takeIf { it.source == source }

	override suspend fun list(
		source: String,
		before: Instant?,
		limit: Int,
	) = plans.values
		.filter { it.source == source && (before == null || it.createdAt < before) }
		.sortedByDescending { it.createdAt }
		.take(limit)
}
