package br.com.sf.route.queue.redis

import br.com.sf.route.core.job.Delivery
import br.com.sf.route.core.job.RouteJobQueue
import io.lettuce.core.Consumer
import io.lettuce.core.RedisBusyException
import io.lettuce.core.RedisClient
import io.lettuce.core.StreamMessage
import io.lettuce.core.XAutoClaimArgs
import io.lettuce.core.XGroupCreateArgs
import io.lettuce.core.XReadArgs
import io.lettuce.core.api.StatefulRedisConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

private const val FIELD = "jobId"

/** A Redis stream read by a consumer group: each entry goes to one consumer until it is acknowledged. */
class RedisStreamsQueue(
	private val client: RedisClient,
	private val stream: String = "route:jobs",
	private val group: String = "route-workers",
	/** An entry delivered this long ago and not acknowledged belongs to a consumer that died. */
	private val claimAfter: Duration = 1.minutes,
) : RouteJobQueue,
	AutoCloseable {
	private val shared: StatefulRedisConnection<String, String> by lazy { client.connect() }

	override suspend fun publish(jobId: UUID) {
		shared.reactive().xadd(stream, mapOf(FIELD to jobId.toString())).awaitSingle()
	}

	override fun consume(): Flow<Delivery> =
		flow {
			// a blocking read holds its connection, so each consumer has its own
			client.connect().use { connection ->
				createGroup(connection)
				val consumer = Consumer.from(group, UUID.randomUUID().toString())
				while (true) {
					val message = abandoned(connection, consumer) ?: next(connection, consumer)
					if (message != null) emit(RedisDelivery(message.id, UUID.fromString(message.body.getValue(FIELD))))
				}
			}
		}

	private suspend fun createGroup(connection: StatefulRedisConnection<String, String>) {
		try {
			connection
				.reactive()
				.xgroupCreate(XReadArgs.StreamOffset.from(stream, "0"), group, XGroupCreateArgs.Builder.mkstream())
				.awaitSingle()
		} catch (e: RedisBusyException) {
			// the group already exists
		}
	}

	private suspend fun abandoned(
		connection: StatefulRedisConnection<String, String>,
		consumer: Consumer<String>,
	): StreamMessage<String, String>? =
		connection
			.reactive()
			.xautoclaim(stream, XAutoClaimArgs.Builder.xautoclaim(consumer, claimAfter.toJavaDuration(), "0-0").count(1))
			.awaitSingle()
			.messages
			.firstOrNull()

	private suspend fun next(
		connection: StatefulRedisConnection<String, String>,
		consumer: Consumer<String>,
	): StreamMessage<String, String>? =
		connection
			.reactive()
			.xreadgroup(
				consumer,
				XReadArgs.Builder.count(1).block(1000),
				XReadArgs.StreamOffset.lastConsumed(stream),
			).awaitFirstOrNull()

	private inner class RedisDelivery(
		private val messageId: String,
		override val jobId: UUID,
	) : Delivery {
		override suspend fun confirm() {
			shared.reactive().xack(stream, group, messageId).awaitSingle()
			shared.reactive().xdel(stream, messageId).awaitSingle()
		}

		override suspend fun giveBack() {
			publish(jobId)
			confirm()
		}
	}

	override fun close() {
		client.shutdown()
	}
}
