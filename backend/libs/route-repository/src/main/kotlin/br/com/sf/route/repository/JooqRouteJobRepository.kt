package br.com.sf.route.repository

import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.job.RouteJob
import br.com.sf.route.core.job.RouteJobRepository
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import reactor.core.publisher.Flux
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

private val table = DSL.table("route_job")
private val id = DSL.field("id", SQLDataType.UUID)
private val source = DSL.field("source", SQLDataType.CLOB)
private val status = DSL.field("status", SQLDataType.CLOB)
private val points = DSL.field("points", SQLDataType.CLOB)
private val vehicle = DSL.field("vehicle", SQLDataType.CLOB)
private val avoid = DSL.field("avoid", SQLDataType.CLOB)
private val size = DSL.field("size", SQLDataType.CLOB)
private val departure = DSL.field("departure_time", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val solvers = DSL.field("solvers", SQLDataType.CLOB)
private val attempts = DSL.field("attempts", SQLDataType.INTEGER)
private val planIds = DSL.field("plan_ids", SQLDataType.CLOB)
private val error = DSL.field("error", SQLDataType.CLOB)
private val leaseUntil = DSL.field("lease_until", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val createdAt = DSL.field("created_at", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val updatedAt = DSL.field("updated_at", SQLDataType.TIMESTAMPWITHTIMEZONE)

private val columns =
	listOf(id, source, status, points, vehicle, size, avoid, departure, solvers, attempts, planIds, error, createdAt, updatedAt)

private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

private fun now() = Instant.now().utc()

/** Each status change is one conditional UPDATE, so two workers can never both win it. */
class JooqRouteJobRepository(
	private val db: DSLContext,
) : RouteJobRepository {
	override suspend fun create(job: RouteJob) {
		db
			.insertInto(table)
			.set(id, job.id)
			.set(source, job.source)
			.set(status, job.status.name)
			.set(points, Json.write(job.request.points))
			.set(vehicle, job.request.vehicle.name)
			.set(avoid, Json.write(job.request.avoid))
			.set(size, Json.write(job.request.size))
			.set(departure, job.request.departureTime?.utc())
			.set(solvers, Json.write(job.solvers))
			.set(attempts, job.attempts)
			.set(planIds, Json.write(job.planIds))
			.set(createdAt, job.createdAt.utc())
			.set(updatedAt, job.updatedAt.utc())
			.awaitSingle()
	}

	override suspend fun find(id: UUID): RouteJob? =
		select(
			br.com.sf.route.repository.id
				.eq(id),
		).awaitFirstOrNull()?.toJob()

	override suspend fun countQueued(): Long =
		Flux
			.from(db.selectCount().from(table).where(status.eq(JobStatus.QUEUED.name)))
			.map { it.value1().toLong() }
			.awaitSingle()

	override suspend fun claim(
		id: UUID,
		leaseUntil: Instant,
	): RouteJob? =
		db
			.update(table)
			.set(status, JobStatus.RUNNING.name)
			.set(attempts, attempts.plus(1))
			.set(br.com.sf.route.repository.leaseUntil, leaseUntil.utc())
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(status.eq(JobStatus.QUEUED.name))
			.returningResult(columns)
			.awaitFirstOrNull()
			?.toJob()

	override suspend fun renewLease(
		id: UUID,
		leaseUntil: Instant,
	): Boolean =
		db
			.update(table)
			.set(br.com.sf.route.repository.leaseUntil, leaseUntil.utc())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(status.eq(JobStatus.RUNNING.name))
			.awaitSingle() > 0

	override suspend fun finish(
		id: UUID,
		status: JobStatus,
		planIds: List<UUID>,
		error: String?,
	) {
		db
			.update(table)
			.set(br.com.sf.route.repository.status, status.name)
			.set(br.com.sf.route.repository.planIds, Json.write(planIds))
			.set(br.com.sf.route.repository.error, error)
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(
				br.com.sf.route.repository.status
					.eq(JobStatus.RUNNING.name),
			).awaitSingle()
	}

	override suspend fun requeue(id: UUID) {
		db
			.update(table)
			.set(status, JobStatus.QUEUED.name)
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(status.eq(JobStatus.RUNNING.name))
			.awaitSingle()
	}

	override suspend fun cancel(id: UUID): Boolean =
		db
			.update(table)
			.set(status, JobStatus.CANCELLED.name)
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(status.`in`(JobStatus.QUEUED.name, JobStatus.RUNNING.name))
			.awaitSingle() > 0

	override suspend fun expiredLeases(now: Instant): List<RouteJob> =
		select(status.eq(JobStatus.RUNNING.name).and(leaseUntil.lt(now.utc()))).map { it.toJob() }.collectList().awaitSingle()

	override suspend fun queuedSince(before: Instant): List<UUID> =
		select(status.eq(JobStatus.QUEUED.name).and(updatedAt.lt(before.utc())))
			.map { it.get(id)!! }
			.collectList()
			.awaitSingle()

	private fun select(condition: Condition): Flux<Record> =
		Flux.from(
			db
				.select(columns)
				.from(table)
				.where(condition)
				.limit(500),
		)

	private fun Record.toJob() =
		RouteJob(
			id = get(br.com.sf.route.repository.id)!!,
			source = get(br.com.sf.route.repository.source)!!,
			request =
				RouteRequest(
					Json.points(get(points)!!),
					Vehicle.valueOf(get(vehicle)!!),
					Json.areas(get(avoid)!!),
					get(departure)?.toInstant(),
					Json.size(get(br.com.sf.route.repository.size)),
				),
			solvers = Json.strings(get(solvers)!!),
			status = JobStatus.valueOf(get(br.com.sf.route.repository.status)!!),
			attempts = get(attempts)!!,
			planIds = Json.strings(get(br.com.sf.route.repository.planIds)!!).map(UUID::fromString),
			error = get(br.com.sf.route.repository.error),
			createdAt = get(createdAt)!!.toInstant(),
			updatedAt = get(updatedAt)!!.toInstant(),
		)
}
