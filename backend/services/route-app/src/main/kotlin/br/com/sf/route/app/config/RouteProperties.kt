package br.com.sf.route.app.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("route")
data class RouteProperties(
	/** Comma separated `source:key` pairs. With none, every call is refused. */
	val apiKeys: String = "",
	val defaultSolver: String = "graphhopper",
	/** Settings handed to the solvers, such as `graphs-directory`. */
	val solver: Map<String, String> = emptyMap(),
	val limits: Limits = Limits(),
	val queue: Queue = Queue(),
	val jobs: Jobs = Jobs(),
) {
	data class Queue(
		/** `postgres` or `redis`. */
		val type: String = "postgres",
		val redisUrl: String = "redis://localhost:6379",
	)

	data class Jobs(
		val workers: Int = 2,
		val maxQueued: Int = 1000,
		val sweepEvery: Duration = Duration.ofSeconds(10),
		val eventsPollEvery: Duration = Duration.ofMillis(300),
	)

	data class Limits(
		val concurrentComputations: Int = Runtime.getRuntime().availableProcessors(),
		val waitingRequests: Int = 100,
		val maxWait: Duration = Duration.ofSeconds(2),
		val maxPoints: Int = 25,
		val requestsPerSecondPerSource: Int = 20,
	)
}
