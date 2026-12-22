package br.com.sf.route.queue.postgres

import br.com.sf.route.core.job.Delivery
import br.com.sf.route.core.job.RouteJobQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import reactor.core.publisher.Flux
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val table = DSL.table("route_queue")
private val jobId = DSL.field("job_id", SQLDataType.UUID)

/**
 * A table as a queue. Taking a row removes it, skipping rows other workers are taking. A worker that dies afterwards
 * loses nothing: the job is still in `route_job`, and the sweep publishes it again.
 */
class PostgresQueue(
	private val db: DSLContext,
	private val pollEvery: Duration = 200.milliseconds,
) : RouteJobQueue {
	override suspend fun publish(jobId: UUID) {
		db.insertInto(table).set(br.com.sf.route.queue.postgres.jobId, jobId).awaitSingle()
	}

	override fun consume(): Flow<Delivery> =
		flow {
			while (true) {
				val id = take()
				if (id == null) {
					delay(pollEvery)
				} else {
					emit(PostgresDelivery(id))
				}
			}
		}

	private suspend fun take(): UUID? =
		Flux
			.from(
				db.resultQuery(
					"DELETE FROM route_queue WHERE id = " +
						"(SELECT id FROM route_queue ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING job_id",
				),
			).map { it.get("job_id", UUID::class.java) }
			.awaitFirstOrNull()

	private inner class PostgresDelivery(
		override val jobId: UUID,
	) : Delivery {
		override suspend fun confirm() = Unit

		override suspend fun giveBack() = publish(jobId)
	}
}
