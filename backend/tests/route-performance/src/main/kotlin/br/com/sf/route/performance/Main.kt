package br.com.sf.route.performance

import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDateTime
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds

private const val TRIPS = 60
private const val SEED = 7

private fun env(
	name: String,
	default: String,
) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

/**
 * Arguments are scenario names. Everything else comes from the environment: see the Makefile and the README.
 * Ends with 1 when a requirement was not met.
 */
fun main(args: Array<String>): Unit =
	runBlocking {
		val solver = env("PERF_SOLVER", "graphhopper")
		val queue = env("PERF_QUEUE", "postgres")
		val api = Api(env("PERF_URL", "http://localhost:8090"), env("PERF_KEY", ""), solver)
		val settings =
			Settings(
				rate = env("PERF_RATE", "20").toInt(),
				duration = env("PERF_SECONDS", "60").toInt().seconds,
				p95 = env("PERF_P95_MILLIS", "500").toDouble(),
				jobs = env("PERF_JOBS", "900").toInt(),
				kill = env("PERF_KILL", "").split(' ').filter { it.isNotBlank() },
				start = env("PERF_START", "").split(' ').filter { it.isNotBlank() },
			)
		val scenarios = Scenarios(api, api.trips(TRIPS, SEED), settings)
		val names = args.toList().ifEmpty { listOf("smoke") }
		val unknown = names - scenarios.all.keys
		require(unknown.isEmpty()) { "unknown scenarios $unknown; there are ${scenarios.all.keys}" }

		val setup = "solver $solver, queue $queue"
		println(setup)
		val report = StringBuilder("Performance run of ${LocalDateTime.now().withNano(0)}: $setup\n")
		var passed = true
		for (name in names) {
			val outcome = scenarios.all.getValue(name)()
			val text =
				buildString {
					appendLine("\n== ${outcome.scenario}")
					outcome.notes.forEach { appendLine("  $it") }
					outcome.checks.forEach { appendLine("  [${if (it.passed) "PASS" else "FAIL"}] ${it.name} (${it.measured})") }
				}
			print(text)
			report.append(text)
			passed = passed && outcome.checks.all { it.passed }
		}
		val file = File("reports/performance/$solver-$queue-${names.joinToString("-")}.txt")
		file.parentFile.mkdirs()
		file.writeText(report.toString())
		println("\nreport: ${file.absolutePath}")
		exitProcess(if (passed) 0 else 1)
	}
