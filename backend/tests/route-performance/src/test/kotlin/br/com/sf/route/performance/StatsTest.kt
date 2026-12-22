package br.com.sf.route.performance

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class StatsTest {
	@Test
	fun `takes percentiles by the nearest rank`() {
		val values = (1..100).map { it.toDouble() }

		assertEquals(50.0, Summary.percentile(values, 50))
		assertEquals(95.0, Summary.percentile(values, 95))
		assertEquals(7.0, Summary.percentile(listOf(7.0), 99))
		assertEquals(0.0, Summary.percentile(emptyList(), 95))
	}

	@Test
	fun `keeps refusals apart from failures, and out of the latencies`() {
		val samples = listOf(Sample(200, 10.0), Sample(429, 1.0, retryAfter = true), Sample(429, 1.0), Sample(503, 5.0), Sample(0, 15_000.0))

		val summary = Summary.of(samples, 2.0)

		assertEquals(listOf(1, 2, 1, 2), listOf(summary.ok, summary.refused, summary.refusedWithoutRetry, summary.failed))
		assertEquals(0.5, summary.perSecond)
		assertEquals(10.0, summary.p99)
	}

	@Test
	fun `calls as many times as the rate and the time ask`() =
		runTest {
			val samples = atRate(10, 2.seconds) { Sample(200, it.toDouble()) }

			assertEquals(20, samples.size)
		}
}
