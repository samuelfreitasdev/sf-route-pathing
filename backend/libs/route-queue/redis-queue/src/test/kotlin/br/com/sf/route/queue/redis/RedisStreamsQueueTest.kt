package br.com.sf.route.queue.redis

import br.com.sf.route.core.RouteJobQueueContract
import io.lettuce.core.RedisClient
import org.testcontainers.containers.GenericContainer
import org.testcontainers.utility.DockerImageName
import java.util.UUID

class RedisStreamsQueueTest : RouteJobQueueContract() {
	companion object {
		private val redis by lazy {
			GenericContainer(DockerImageName.parse("redis:8.12-alpine")).withExposedPorts(6379).also { it.start() }
		}
		private val client by lazy { RedisClient.create("redis://${redis.host}:${redis.firstMappedPort}") }
	}

	override fun queue() = RedisStreamsQueue(client, stream = "test:${UUID.randomUUID()}")
}
