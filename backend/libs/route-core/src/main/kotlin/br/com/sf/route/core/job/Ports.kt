package br.com.sf.route.core.job

import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

/** The jobs and their status: always the source of truth. Every status change is a single atomic operation. */
interface RouteJobRepository {
	suspend fun create(job: RouteJob)

	suspend fun find(id: UUID): RouteJob?

	suspend fun countQueued(): Long

	/** QUEUED to RUNNING, counting one attempt. Null when somebody else took it, or it is no longer queued. */
	suspend fun claim(
		id: UUID,
		leaseUntil: Instant,
	): RouteJob?

	/** Extends the lease of a RUNNING job. False when it is no longer running, for instance because it was cancelled. */
	suspend fun renewLease(
		id: UUID,
		leaseUntil: Instant,
	): Boolean

	/** Ends a RUNNING job. Does nothing if it was cancelled meanwhile. */
	suspend fun finish(
		id: UUID,
		status: JobStatus,
		planIds: List<UUID>,
		error: String?,
	)

	/** RUNNING back to QUEUED. */
	suspend fun requeue(id: UUID)

	/** False when the job had already finished. */
	suspend fun cancel(id: UUID): Boolean

	suspend fun expiredLeases(now: Instant): List<RouteJob>

	suspend fun queuedSince(before: Instant): List<UUID>
}

/** One identifier handed to a worker. */
interface Delivery {
	val jobId: UUID

	suspend fun confirm()

	suspend fun giveBack()
}

/**
 * Only carries identifiers, at least once. A collector asks for the next one only when it is free, so a busy worker
 * leaves work in the queue.
 */
interface RouteJobQueue {
	suspend fun publish(jobId: UUID)

	fun consume(): Flow<Delivery>
}
