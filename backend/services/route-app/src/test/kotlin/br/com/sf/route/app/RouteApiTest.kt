package br.com.sf.route.app

import br.com.sf.route.graph.GridMap
import br.com.sf.route.repository.TestDatabase
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalManagementPort
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.reactive.server.WebTestClient
import java.io.File
import java.nio.file.Files

@SpringBootTest(
	webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
	properties = [
		"route.api-keys=test:test-key",
		"management.server.port=0",
		"route.limits.max-points=3",
		// the tests call faster than a person would
		"route.limits.requests-per-second-per-source=1000",
	],
)
class RouteApiTest {
	companion object {
		private val directory: File = Files.createTempDirectory("route-api-test").toFile().also { it.deleteOnExit() }

		@JvmStatic
		@DynamicPropertySource
		fun graph(registry: DynamicPropertyRegistry) {
			GridMap.build(directory)
			registry.add("route.solver.graphs-directory") { directory.resolve("graphs").absolutePath }
			val database = TestDatabase.container
			registry.add("spring.r2dbc.url") { TestDatabase.r2dbcUrl }
			registry.add("spring.r2dbc.username") { database.username }
			registry.add("spring.r2dbc.password") { database.password }
			registry.add("spring.flyway.url") { database.jdbcUrl }
			registry.add("spring.flyway.user") { database.username }
			registry.add("spring.flyway.password") { database.password }
		}
	}

	@LocalServerPort
	private var port = 0

	@LocalManagementPort
	private var managementPort = 0

	private val client by lazy { WebTestClient.bindToServer().baseUrl("http://localhost:$port").build() }

	private fun point(junction: Int) = GridMap.coordinate(junction).let { """{"latitude":${it.first},"longitude":${it.second}}""" }

	private fun post(
		body: String,
		key: String? = "test-key",
	) = client
		.post()
		.uri("/api/v1/routes")
		.contentType(MediaType.APPLICATION_JSON)
		.headers { if (key != null) it.set("X-API-Key", key) }
		.bodyValue(body)
		.exchange()

	@Test
	fun `returns the route with GeoJSON path for each solver asked for`() {
		post("""{"points":[${point(1)},${point(9)}],"vehicle":"car","solvers":["graphhopper","haversine"]}""")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.routes[0].solver")
			.isEqualTo("graphhopper")
			.jsonPath("$.routes[0].path.type")
			.isEqualTo("LineString")
			.jsonPath("$.routes[0].path.coordinates[0][0]")
			.isEqualTo(-38.54)
			.jsonPath("$.routes[0].legs.length()")
			.isEqualTo(1)
			.jsonPath("$.routes[1].solver")
			.isEqualTo("haversine")
	}

	@Test
	fun `refuses calls without a valid key`() {
		listOf(null, "wrong").forEach { key ->
			post("""{"points":[${point(1)},${point(9)}],"vehicle":"car"}""", key)
				.expectStatus()
				.isUnauthorized
				.expectHeader()
				.contentType(MediaType.APPLICATION_PROBLEM_JSON)
		}
	}

	@Test
	fun `answers problem details for bad input`() {
		post("""{"points":""").expectStatus().isBadRequest
		post("""{"points":[${point(1)}],"vehicle":"car"}""").expectStatus().isEqualTo(422)
		post("""{"points":[${point(1)},${point(9)}],"vehicle":"boat"}""").expectStatus().isEqualTo(422)
		post("""{"points":[${point(1)},{"latitude":-10,"longitude":-50}],"vehicle":"car"}""").expectStatus().isEqualTo(422)
		post("""{"points":[${point(1)},${point(2)},${point(3)},${point(4)}],"vehicle":"car"}""").expectStatus().isEqualTo(413)
		post("""{"points":[],"vehicle":"${"x".repeat(300_000)}"}""").expectStatus().isEqualTo(413)
	}

	private fun get(uri: String) =
		client
			.get()
			.uri(uri)
			.header("X-API-Key", "test-key")
			.exchange()

	private val body = { """{"points":[${point(1)},${point(9)}],"vehicle":"car"}""" }

	private fun idIn(json: ByteArray) = Regex(""""id":"([0-9a-f-]{36})"""").find(String(json))!!.groupValues[1]

	@Test
	fun `keeps the computed route so it can be looked up later`() {
		val id =
			idIn(
				post(body())
					.expectStatus()
					.isOk
					.expectBody()
					.returnResult()
					.responseBody!!,
			)

		get("/api/v1/routes/$id")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.solver")
			.isEqualTo("graphhopper")
		get("/api/v1/routes?limit=1")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.routes.length()")
			.isEqualTo(1)
		get("/api/v1/routes/00000000-0000-0000-0000-000000000000").expectStatus().isNotFound
	}

	@Test
	fun `accepts a job, reports its changes and gives the route when done`() {
		val accepted =
			client
				.post()
				.uri("/api/v1/route-jobs")
				.header("X-API-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON)
				.bodyValue(body())
				.exchange()
				.expectStatus()
				.isAccepted
				.expectHeader()
				.exists("Location")
				.expectBody()
				.returnResult()
				.responseBody!!
		val id = idIn(accepted)

		val events =
			String(
				get("/api/v1/route-jobs/$id/events")
					.expectStatus()
					.isOk
					.expectBody()
					.returnResult()
					.responseBody!!,
			)

		assertTrue("event:DONE" in events) { events }
		get("/api/v1/route-jobs/$id")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.routes[0].distanceMeters")
			.isNumber
		client
			.delete()
			.uri("/api/v1/route-jobs/$id")
			.header("X-API-Key", "test-key")
			.exchange()
			.expectStatus()
			.isEqualTo(409)
	}

	@Test
	fun `refuses areas for a solver that cannot avoid them, and keeps them with the route otherwise`() {
		val corners = """[{"latitude":-3.70,"longitude":-38.50},{"latitude":-3.70,"longitude":-38.49},{"latitude":-3.69,"longitude":-38.49}]"""
		val common = """"points":[${point(1)},${point(9)}],"vehicle":"car","avoid":[$corners]"""

		post("""{$common,"solvers":["haversine"]}""").expectStatus().isEqualTo(422)
		val id =
			idIn(
				post("""{$common}""")
					.expectStatus()
					.isOk
					.expectBody()
					.returnResult()
					.responseBody!!,
			)
		get("/api/v1/routes/$id")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.avoid[0].length()")
			.isEqualTo(3)
	}

	private fun importTrack(): String {
		val positions =
			(0..8).joinToString(",") {
				"""{"latitude":-3.750,"longitude":${-38.540 + it * 0.002},"time":"2026-01-01T12:00:${10 + it * 5}Z"}"""
			}
		val body =
			client
				.post()
				.uri("/api/v1/tracks/imports?vehicle=car&name=drive")
				.header("X-API-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON)
				.bodyValue("""{"version":1,"points":[$positions]}""".toByteArray())
				.exchange()
				.expectStatus()
				.isAccepted
				.expectBody()
				.returnResult()
				.responseBody!!
		val id = idIn(body)
		repeat(50) {
			val track =
				String(
					get("/api/v1/tracks/$id")
						.expectStatus()
						.isOk
						.expectBody()
						.returnResult()
						.responseBody!!,
				)
			if (""""status":"MATCHED"""" in track) return id
			Thread.sleep(200)
		}
		error("the recording was not matched")
	}

	@Test
	fun `imports a recording, puts it on the streets and deletes it`() {
		val id = importTrack()

		get("/api/v1/tracks/$id")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.match.wayIds[0]")
			.isEqualTo(101)
			.jsonPath("$.positions.length()")
			.isEqualTo(9)
		assertEquals(id, importTrack(), "the same file is the same recording")
		client
			.delete()
			.uri("/api/v1/tracks/$id")
			.header("X-API-Key", "test-key")
			.exchange()
			.expectStatus()
			.isNoContent
		get("/api/v1/tracks/$id").expectStatus().isNotFound
	}

	@Test
	fun `learns speeds from a recording, uses them in routes and takes them back`() {
		val track = importTrack()

		val calibration =
			String(
				client
					.post()
					.uri("/api/v1/calibrations?minSamples=1")
					.header("X-API-Key", "test-key")
					.exchange()
					.expectStatus()
					.isCreated
					.expectBody()
					.returnResult()
					.responseBody!!,
			)
		val version = checkNotNull(Regex(""""version":(\d+)""").find(calibration)).groupValues[1]

		val departing = """"points":[${point(1)},${point(2)}],"vehicle":"car","departureTime":"2026-01-05T13:00:00Z""""
		val route =
			String(
				post("{$departing}")
					.expectStatus()
					.isOk
					.expectBody()
					.returnResult()
					.responseBody!!,
			)
		val id = idIn(route.toByteArray())
		get("/api/v1/routes/$id")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.departureTime")
			.isEqualTo("2026-01-05T13:00:00Z")

		client
			.delete()
			.uri("/api/v1/calibrations/$version")
			.header("X-API-Key", "test-key")
			.exchange()
			.expectStatus()
			.isNoContent
		get("/api/v1/calibrations")
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$.calibrations[?(@.version == $version)]")
			.isEmpty
		client
			.delete()
			.uri("/api/v1/tracks/$track")
			.header("X-API-Key", "test-key")
			.exchange()
	}

	@Test
	fun `lists the solvers`() {
		client
			.get()
			.uri("/api/v1/solvers")
			.header("X-API-Key", "test-key")
			.exchange()
			.expectStatus()
			.isOk
			.expectBody()
			.jsonPath("$[*].name")
			.isEqualTo(listOf("graphhopper", "haversine"))
	}

	@Test
	fun `every metric named in the Grafana dashboards is exposed`() {
		post("""{"points":[${point(1)},${point(9)}],"vehicle":"car"}""").expectStatus().isOk
		post("""{"points":[${point(1)},${point(9)}],"vehicle":"car"}""", null).expectStatus().isUnauthorized
		// job metrics only exist after a job has ended
		val job =
			client
				.post()
				.uri("/api/v1/route-jobs")
				.header("X-API-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON)
				.bodyValue(body())
				.exchange()
				.expectStatus()
				.isAccepted
				.expectBody()
				.returnResult()
				.responseBody!!
		get("/api/v1/route-jobs/${idIn(job)}/events")
			.expectStatus()
			.isOk
			.expectBody()
			.returnResult()
		// and those of recordings, after one has been matched
		importTrack()
		val exposed =
			WebTestClient
				.bindToServer()
				.baseUrl("http://localhost:$managementPort")
				// the page grows with every address that has been called
				.codecs { it.defaultCodecs().maxInMemorySize(4 * 1024 * 1024) }
				.build()
				.get()
				.uri("/actuator/prometheus")
				.exchange()
				.expectStatus()
				.isOk
				.expectBody(String::class.java)
				.returnResult()
				.responseBody!!
		val dashboards = File("../../../infra/observability/grafana/dashboards").listFiles { file -> file.extension == "json" }!!
		val used =
			dashboards
				.flatMap { Regex("(route|http_server|jvm|process|system)_[a-z_]+").findAll(it.readText()).map { match -> match.value } }
				.toSet()

		assertTrue(used.isNotEmpty())
		// counters for refusals only exist after the first refusal by load
		val missing = used.filterNot { it in exposed || it.startsWith("route_rejected") }
		assertTrue(missing.isEmpty()) { "not exposed: $missing" }
	}
}
