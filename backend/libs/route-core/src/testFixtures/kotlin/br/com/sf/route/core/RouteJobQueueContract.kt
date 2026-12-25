package br.com.sf.route.core

import br.com.sf.route.core.job.RouteJobQueue
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/** The behaviour every queue implementation must have. */
abstract class RouteJobQueueContract {
	/** An empty queue. */
	abstract fun queue(): RouteJobQueue

	// the queue is made before the clock starts: the first one may wait for a database image to be downloaded
	private fun test(block: suspend (RouteJobQueue) -> Unit) {
		val queue = queue()
		runBlocking { withTimeout(20.seconds) { block(queue) } }
	}

	@Test
	fun `delivers every published identifier once, when confirmed`() =
		test { queue ->
			val ids = List(3) { UUID.randomUUID() }
			ids.forEach { queue.publish(it) }

			val received = queue.consume().take(3).toList()
			received.forEach { it.confirm() }

			assertEquals(ids.toSet(), received.map { it.jobId }.toSet())
		}

	@Test
	fun `two consumers do not receive the same identifier`() =
		test { queue ->
			val ids = List(10) { UUID.randomUUID() }
			ids.forEach { queue.publish(it) }

			val halves =
				kotlinx.coroutines.coroutineScope {
					List(2) {
						async {
							queue
								.consume()
								.take(5)
								.toList()
								.onEach { it.confirm() }
								.map { it.jobId }
						}
					}.map { it.await() }
				}

			assertEquals(ids.toSet(), halves.flatten().toSet())
		}

	@Test
	fun `delivers again what was given back`() =
		test { queue ->
			val id = UUID.randomUUID()
			queue.publish(id)

			queue.consume().first().giveBack()

			assertEquals(
				id,
				queue
					.consume()
					.first()
					.also { it.confirm() }
					.jobId,
			)
		}
}
