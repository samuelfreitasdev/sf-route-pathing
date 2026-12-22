package br.com.sf.route.app.security

import br.com.sf.route.app.config.RouteProperties
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.server.CoWebFilter
import org.springframework.web.server.CoWebFilterChain
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

private val logger = KotlinLogging.logger {}
const val API_KEY_HEADER = "X-API-Key"

/** Exchange attribute holding the name of the caller. */
const val SOURCE_ATTRIBUTE = "route.source"

/** Requires a known key under `/api/`, and limits how often each source may call. */
@Component
class ApiKeyFilter(
	properties: RouteProperties,
	private val registry: MeterRegistry,
) : CoWebFilter() {
	private val perSecond = properties.limits.requestsPerSecondPerSource

	private val sources: List<Pair<String, ByteArray>> =
		properties.apiKeys
			.split(',')
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.map {
				val (source, key) = it.split(':', limit = 2).also { parts -> require(parts.size == 2) { "api keys are source:key" } }
				require(source.isNotBlank() && key.isNotBlank()) { "api keys are source:key" }
				source to hash(key)
			}

	// second and calls made in it, per source; bounded by the number of configured sources
	private val windows = ConcurrentHashMap<String, Pair<Long, Int>>()

	init {
		if (sources.isEmpty()) logger.warn { "no api key configured: every call to the API will be refused" }
	}

	override suspend fun filter(
		exchange: ServerWebExchange,
		chain: CoWebFilterChain,
	) {
		val path =
			exchange.request.path
				.pathWithinApplication()
				.value()
		if (!path.startsWith("/api/")) return chain.filter(exchange)

		val source = sourceOf(exchange.request.headers.getFirst(API_KEY_HEADER))
		when {
			source == null -> {
				refuse(exchange, HttpStatus.UNAUTHORIZED, "missing or invalid API key")
			}

			!allow(source) -> {
				registry.counter("route.rejected", "reason", "rate-limit").increment()
				exchange.response.headers.set(HttpHeaders.RETRY_AFTER, "1")
				refuse(exchange, HttpStatus.TOO_MANY_REQUESTS, "too many requests")
			}

			else -> {
				registry.counter("route.requests", "source", source).increment()
				exchange.attributes[SOURCE_ATTRIBUTE] = source
				chain.filter(exchange)
			}
		}
	}

	private fun sourceOf(key: String?): String? {
		if (key == null) return null
		val given = hash(key)
		return sources.firstOrNull { MessageDigest.isEqual(it.second, given) }?.first
	}

	private fun allow(source: String): Boolean {
		val now = System.nanoTime() / 1_000_000_000
		val window =
			windows.compute(source) { _, old -> if (old?.first == now) now to old.second + 1 else now to 1 }!!
		return window.second <= perSecond
	}

	private suspend fun refuse(
		exchange: ServerWebExchange,
		status: HttpStatus,
		detail: String,
	) {
		val body = """{"title":"${status.reasonPhrase}","status":${status.value()},"detail":"$detail"}"""
		exchange.response.statusCode = status
		exchange.response.headers.contentType = MediaType.APPLICATION_PROBLEM_JSON
		val buffer = exchange.response.bufferFactory().wrap(body.toByteArray())
		exchange.response.writeWith(Mono.just(buffer)).awaitSingleOrNull()
	}

	private fun hash(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
}
