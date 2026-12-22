package br.com.sf.route.performance

import kotlinx.coroutines.future.await
import tools.jackson.databind.JsonNode
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.random.Random
import kotlin.time.TimeSource

/** A route to ask for, and the distance it gave with the system idle. */
data class Trip(
	val body: String,
	val meters: Double,
)

class Api(
	private val base: String,
	private val key: String,
	private val solver: String,
) {
	private val client =
		HttpClient
			.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5))
			.build()
	private val json = jsonMapper { addModule(kotlinModule()) }

	private fun request(path: String) =
		HttpRequest
			.newBuilder(URI("$base$path"))
			.timeout(Duration.ofSeconds(15))
			.header("X-API-Key", key)
			.header("Content-Type", "application/json")

	private suspend fun send(request: HttpRequest.Builder) = client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).await()

	private suspend fun post(
		path: String,
		body: String,
	) = send(request(path).POST(HttpRequest.BodyPublishers.ofString(body)))

	private fun meters(node: JsonNode) =
		node
			.get("routes")
			.get(0)
			.get("distanceMeters")
			.asDouble()

	suspend fun route(trip: Trip): Sample {
		val start = TimeSource.Monotonic.markNow()

		fun elapsed() = start.elapsedNow().inWholeMicroseconds / 1000.0
		return try {
			val response = post("/api/v1/routes", trip.body)
			val millis = elapsed()
			val wrong = response.statusCode() == 200 && meters(json.readTree(response.body())) != trip.meters
			Sample(response.statusCode(), millis, response.headers().firstValue("Retry-After").isPresent, wrong)
		} catch (e: java.io.IOException) {
			// only that it failed: the message could quote the request
			Sample(0, elapsed())
		}
	}

	/**
	 * Trips with both ends around Fortaleza, always the same for the same seed. Each is asked once while idle, and the
	 * ones without a route (a point in the sea or in a park) are left out.
	 */
	suspend fun trips(
		wanted: Int,
		seed: Int,
	): List<Trip> {
		val random = Random(seed)

		fun point() = mapOf("latitude" to random.nextDouble(-3.82, -3.73), "longitude" to random.nextDouble(-38.60, -38.48))
		val found = mutableListOf<Trip>()
		repeat(wanted * 3) {
			if (found.size == wanted) return found
			val vehicle = listOf("car", "car", "motorcycle", "truck").random(random)
			val body = json.writeValueAsString(mapOf("points" to listOf(point(), point()), "vehicle" to vehicle, "solvers" to listOf(solver)))
			val response = post("/api/v1/routes", body)
			check(response.statusCode() != 401) { "the API refused the key" }
			if (response.statusCode() == 200) found += Trip(body, meters(json.readTree(response.body())))
		}
		check(found.isNotEmpty()) { "no trip could be routed: is the graph the one of Ceará?" }
		return found
	}

	/** The new job's number, or null when the queue refused it. */
	suspend fun submit(trip: Trip): String? {
		val response = post("/api/v1/route-jobs", trip.body)
		return if (response.statusCode() in 200..202) json.readTree(response.body()).get("id").asString() else null
	}

	/** Null when the job cannot be read, as while the server is down. */
	suspend fun jobStatus(id: String): String? =
		try {
			val response = send(request("/api/v1/route-jobs/$id").GET())
			if (response.statusCode() == 200) json.readTree(response.body()).get("status").asString() else null
		} catch (e: java.io.IOException) {
			null
		}
}
