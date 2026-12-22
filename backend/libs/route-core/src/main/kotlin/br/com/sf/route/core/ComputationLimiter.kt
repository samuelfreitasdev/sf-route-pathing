package br.com.sf.route.core

import br.com.sf.route.core.solver.OverloadedException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration

/** Limits how many computations run at once, and how many may wait, and for how long, for a free slot. */
class ComputationLimiter(
	private val maxActive: Int,
	private val maxWaiting: Int,
	private val maxWait: Duration,
) {
	private val slots = Semaphore(maxActive)
	private val waiting = AtomicInteger()

	val active: Int get() = maxActive - slots.availablePermits

	suspend fun <T> run(block: suspend () -> T): T {
		var acquired = slots.tryAcquire()
		try {
			if (!acquired) {
				if (waiting.incrementAndGet() > maxWaiting) {
					waiting.decrementAndGet()
					throw OverloadedException()
				}
				try {
					withTimeoutOrNull(maxWait) {
						slots.acquire()
						acquired = true
					}
				} finally {
					waiting.decrementAndGet()
				}
			}
			if (!acquired) throw OverloadedException()
			return block()
		} finally {
			if (acquired) slots.release()
		}
	}
}
