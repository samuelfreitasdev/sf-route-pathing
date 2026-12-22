package br.com.sf.route.performance

import kotlin.math.ceil

/** One call: [status] is 0 when no answer came (refused connection, or too slow). */
data class Sample(
	val status: Int,
	val millis: Double,
	val retryAfter: Boolean = false,
	/** An answer that differs from what the same request got with the system idle. */
	val wrong: Boolean = false,
)

data class Summary(
	val calls: Int,
	val ok: Int,
	/** Refused on purpose, with 429: the system protecting itself. */
	val refused: Int,
	/** Refusals that did not say when to try again. */
	val refusedWithoutRetry: Int,
	/** Anything else: server errors, timeouts, lost connections. */
	val failed: Int,
	val wrong: Int,
	val perSecond: Double,
	val p50: Double,
	val p95: Double,
	val p99: Double,
	val max: Double,
) {
	val refusedShare: Double get() = if (calls == 0) 0.0 else refused.toDouble() / calls

	companion object {
		/** Latencies are of the answered calls only: a quick refusal would make them look better than they are. */
		fun of(
			samples: List<Sample>,
			seconds: Double,
		): Summary {
			val answered = samples.filter { it.status == 200 }.map { it.millis }.sorted()
			val refused = samples.filter { it.status == 429 }
			return Summary(
				calls = samples.size,
				ok = answered.size,
				refused = refused.size,
				refusedWithoutRetry = refused.count { !it.retryAfter },
				failed = samples.size - answered.size - refused.size,
				wrong = samples.count { it.wrong },
				perSecond = if (seconds > 0) answered.size / seconds else 0.0,
				p50 = percentile(answered, 50),
				p95 = percentile(answered, 95),
				p99 = percentile(answered, 99),
				max = answered.lastOrNull() ?: 0.0,
			)
		}

		/** The smallest value that at least [percent] of the sorted values do not exceed. */
		fun percentile(
			sorted: List<Double>,
			percent: Int,
		): Double = if (sorted.isEmpty()) 0.0 else sorted[(ceil(sorted.size * percent / 100.0).toInt() - 1).coerceAtLeast(0)]
	}
}

/** One requirement of a scenario and what was measured. */
data class Check(
	val name: String,
	val passed: Boolean,
	val measured: String,
)
