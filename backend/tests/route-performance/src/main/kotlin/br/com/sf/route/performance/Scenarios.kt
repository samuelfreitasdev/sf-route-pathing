package br.com.sf.route.performance

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

class Settings(
	/** Rate of the steady scenarios, in calls per second. */
	val rate: Int,
	val duration: Duration,
	/** Longest acceptable p95 under the expected load, in milliseconds. */
	val p95: Double,
	val jobs: Int,
	/** The command that kills the server and the one that brings it back, for the recovery scenario. */
	val kill: List<String>,
	val start: List<String>,
)

/** What a scenario found: its requirements, and lines of numbers worth reading. */
data class Outcome(
	val scenario: String,
	val checks: List<Check>,
	val notes: List<String>,
)

fun line(
	label: String,
	s: Summary,
): String =
	String.format(
		Locale.ROOT,
		"%-18s %6d calls  %6d ok  %5d refused  %3d failed  %3d wrong  %6.1f/s  p50 %6.0f  p95 %6.0f  p99 %6.0f  max %6.0f ms",
		label,
		s.calls,
		s.ok,
		s.refused,
		s.failed,
		s.wrong,
		s.perSecond,
		s.p50,
		s.p95,
		s.p99,
		s.max,
	)

class Scenarios(
	private val api: Api,
	private val trips: List<Trip>,
	private val settings: Settings,
) {
	val all: Map<String, suspend () -> Outcome> =
		mapOf(
			"smoke" to ::smoke,
			"load" to ::load,
			"stress" to ::stress,
			"spike" to ::spike,
			"soak" to ::soak,
			"jobs" to ::jobs,
			"recovery" to ::recovery,
		)

	private fun trip(index: Int) = trips[index % trips.size]

	private suspend fun run(
		perSecond: Int,
		duration: Duration,
	): Pair<List<Sample>, Summary> {
		val start = TimeSource.Monotonic.markNow()
		val samples = atRate(perSecond, duration) { api.route(trip(it)) }
		return samples to Summary.of(samples, start.elapsedNow().toDouble(DurationUnit.SECONDS))
	}

	/** Holds at any load: nothing breaks, and nothing is answered wrongly. */
	private fun sound(s: Summary) =
		listOf(
			Check("no server error, timeout or lost connection", s.failed == 0, "${s.failed} failures"),
			Check("same answers as with the system idle", s.wrong == 0, "${s.wrong} different"),
			Check("every refusal says when to retry", s.refusedWithoutRetry == 0, "${s.refusedWithoutRetry} without Retry-After"),
		)

	private fun fast(s: Summary) = Check("p95 up to ${settings.p95.toInt()} ms", s.p95 <= settings.p95, "${s.p95.toInt()} ms")

	/** One call at a time: does it work at all? */
	private suspend fun smoke(): Outcome {
		val start = TimeSource.Monotonic.markNow()
		val samples = trips.map { api.route(it) }
		val summary = Summary.of(samples, start.elapsedNow().toDouble(DurationUnit.SECONDS))
		val checks = sound(summary) + Check("every call answered", summary.ok == summary.calls, "${summary.ok}/${summary.calls}")
		return Outcome("smoke", checks, listOf(line("one at a time", summary)))
	}

	/** The expected use. */
	private suspend fun load(): Outcome {
		val (_, summary) = run(settings.rate, settings.duration)
		val checks = sound(summary) + fast(summary) + Check("nothing refused", summary.refused == 0, "${summary.refused} refused")
		return Outcome("load", checks, listOf(line("${settings.rate}/s", summary)))
	}

	/** More and more, to find the limit and see that it is reached politely. */
	private suspend fun stress(): Outcome {
		val notes = mutableListOf<String>()
		val everything = mutableListOf<Sample>()
		var sustained = 0
		for (rate in listOf(25, 50, 100, 200, 400, 800)) {
			val (samples, summary) = run(rate, 15.seconds)
			everything += samples
			notes += line("$rate/s", summary)
			if (summary.failed == 0 && summary.refusedShare <= 0.01 && summary.p95 <= 2 * settings.p95) sustained = rate
			// once half is refused there is nothing more to learn
			if (summary.refusedShare > 0.5) break
		}
		notes += "highest rate sustained (at most 1% refused): $sustained/s"
		val total = Summary.of(everything, 1.0)
		val floor = Check("sustains the expected rate", sustained >= settings.rate, "$sustained/s, expected ${settings.rate}/s")
		return Outcome("stress", sound(total) + floor, notes)
	}

	/** A sudden crowd, then normal use again. */
	private suspend fun spike(): Outcome {
		val (first, before) = run(settings.rate, 15.seconds)
		val (burst, during) = run(settings.rate * 20, 10.seconds)
		// a few seconds to finish what piled up
		delay(5.seconds)
		val (last, after) = run(settings.rate, 20.seconds)
		val limit = maxOf(2 * before.p95, before.p95 + 100)
		val recovered = Check("back to normal after the crowd", after.p95 <= limit && after.refused == 0, "p95 ${after.p95.toInt()} ms")
		return Outcome(
			"spike",
			sound(Summary.of(first + burst + last, 1.0)) + recovered,
			listOf(line("before", before), line("crowd", during), line("after", after)),
		)
	}

	/** A long steady run: does it degrade with time? */
	private suspend fun soak(): Outcome {
		val (samples, summary) = run(settings.rate, settings.duration)
		val third = samples.size / 3
		val seconds = settings.duration.toDouble(DurationUnit.SECONDS) / 3
		val early = Summary.of(samples.take(third), seconds)
		val late = Summary.of(samples.takeLast(third), seconds)
		val steady =
			Check("the end is not slower than the start", late.p95 <= 1.5 * early.p95 + 50, "p95 ${early.p95.toInt()} to ${late.p95.toInt()} ms")
		return Outcome(
			"soak",
			sound(summary) + fast(summary) + steady,
			listOf(line("whole run", summary), line("first third", early), line("last third", late)),
		)
	}

	private suspend fun submitAll(): List<String?> =
		coroutineScope {
			// a bounded number at a time, as a client sending a batch would
			(0 until settings.jobs).chunked(20).flatMap { group -> group.map { async { api.submit(trip(it)) } }.awaitAll() }
		}

	/** Follows the jobs until all have ended, and returns how each one ended. */
	private suspend fun follow(ids: List<String>): Map<String, Int> {
		val ended = HashMap<String, String>()
		val start = TimeSource.Monotonic.markNow()
		while (ended.size < ids.size && start.elapsedNow() < 180.seconds) {
			ids.filterNot { it in ended }.chunked(20).forEach { group ->
				coroutineScope {
					group.map { id -> async { id to api.jobStatus(id) } }.awaitAll()
				}.forEach { (id, status) -> if (status in setOf("DONE", "FAILED", "CANCELLED")) ended[id] = status!! }
			}
			delay(1.seconds)
		}
		return ids.groupingBy { ended[it] ?: "UNFINISHED" }.eachCount()
	}

	private fun allDone(
		accepted: Int,
		ends: Map<String, Int>,
	) = listOf(
		Check("every job accepted", accepted == settings.jobs, "$accepted/${settings.jobs}"),
		Check("every accepted job finished well", (ends["DONE"] ?: 0) == accepted, ends.toString()),
	)

	/** Work sent to the queue: nothing may be lost. */
	private suspend fun jobs(): Outcome {
		val start = TimeSource.Monotonic.markNow()
		val ids = submitAll().filterNotNull()
		val submitted = start.elapsedNow()
		val ends = follow(ids)
		val notes =
			listOf("${ids.size} jobs sent in ${submitted.inWholeSeconds} s, all ended after ${start.elapsedNow().inWholeSeconds} s: $ends")
		return Outcome("jobs", allDone(ids.size, ends), notes)
	}

	/** The server dies with work in the queue and comes back. */
	private suspend fun recovery(): Outcome {
		val ids = submitAll().filterNotNull()
		execute(settings.kill)
		val start = TimeSource.Monotonic.markNow()
		execute(settings.start)
		val back = start.elapsedNow()
		// without work left when it died, the run would prove nothing
		val left = ids.count { api.jobStatus(it) != "DONE" }
		val ends = follow(ids)
		val notes =
			listOf(
				"killed right after ${ids.size} jobs were accepted; answering again after ${back.inWholeSeconds} s",
				"jobs still to be done when it came back: $left",
				"all ended ${start.elapsedNow().inWholeSeconds} s after the restart began: $ends",
			)
		val tested = Check("there was work left when it died", left > 0, "$left jobs")
		return Outcome("recovery", allDone(ids.size, ends) + tested, notes)
	}

	private fun execute(command: List<String>) {
		val exit = ProcessBuilder(command).inheritIO().start().waitFor()
		check(exit == 0) { "${command.joinToString(" ")} ended with $exit" }
	}
}
