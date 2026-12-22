package br.com.sf.route.queue.postgres

import br.com.sf.route.core.RouteJobQueueContract
import br.com.sf.route.repository.TestDatabase
import kotlinx.coroutines.reactive.awaitSingle
import kotlinx.coroutines.runBlocking

class PostgresQueueTest : RouteJobQueueContract() {
	override fun queue() =
		PostgresQueue(TestDatabase.db).also { runBlocking { TestDatabase.db.query("DELETE FROM route_queue").awaitSingle() } }
}
