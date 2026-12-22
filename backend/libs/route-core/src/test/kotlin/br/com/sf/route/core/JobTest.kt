package br.com.sf.route.core

import br.com.sf.route.core.job.JobService
import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.job.JobWorker
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.solver.OverloadedException
import br.com.sf.route.core.solver.RoutingTimeoutException
import br.com.sf.route.core.solver.Solver
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

class JobTest {
	private val request = RouteRequest(listOf(Coordinate(-3.7, -38.5), Coordinate(-3.8, -38.6)), Vehicle.CAR)
	private val jobs = InMemoryJobs()
	private val queue = InMemoryQueue()
	private val plans = InMemoryPlans()

	private fun solver(solve: suspend () -> Route) =
		object : Solver {
			override val name = "fake"
			override val vehicles = setOf(Vehicle.CAR)

			override suspend fun solve(request: RouteRequest) = solve()
		}

	private fun worker(
		solver: Solver = solver { Route(request.points, listOf(Leg(1.0, 1.0))) },
		clock: Clock = Clock.systemUTC(),
	) = JobWorker(
		jobs,
		queue,
		RouteService(mapOf("fake" to solver), "fake", ComputationLimiter(2, 0, 1.seconds)),
		plans,
		clock = clock,
	)

	private val service = JobService(jobs, queue, maxQueued = 2)

	@Test
	fun `a submitted job ends done, with its route kept`() =
		runTest {
			val job = service.submit("app", request, emptyList())

			worker().process(job.id)

			val done = service.find("app", job.id)!!
			assertEquals(JobStatus.DONE, done.status)
			assertEquals(done.planIds, plans.plans.keys.toList())
			assertEquals(null, service.find("other", job.id))
		}

	@Test
	fun `refuses new jobs when the queue is full`() =
		runTest {
			repeat(2) { service.submit("app", request, emptyList()) }

			assertThrows<OverloadedException> { service.submit("app", request, emptyList()) }
		}

	@Test
	fun `cancelling a running job stops its computation`() =
		runTest {
			val job = service.submit("app", request, emptyList())
			val running = launch { worker(solver { awaitCancellation() }).process(job.id) }
			runCurrent()

			assertEquals(true, service.cancel("app", job.id))
			advanceTimeBy(3.seconds)
			runCurrent()

			assertEquals(true, running.isCompleted)
			assertEquals(JobStatus.CANCELLED, jobs.find(job.id)!!.status)
		}

	@Test
	fun `tries a slow job again and fails it after the last attempt`() =
		runTest {
			val job = service.submit("app", request, emptyList())
			val worker = worker(solver { throw RoutingTimeoutException("too slow") })

			repeat(2) { worker.process(job.id) }
			assertEquals(JobStatus.QUEUED, jobs.find(job.id)!!.status)
			worker.process(job.id)

			assertEquals(JobStatus.FAILED, jobs.find(job.id)!!.status)
		}

	@Test
	fun `the sweep returns an abandoned job to the queue`() =
		runTest {
			val job = service.submit("app", request, emptyList())
			jobs.claim(job.id, Instant.now().minusSeconds(1))

			worker(clock = Clock.fixed(Instant.now(), ZoneOffset.UTC)).sweep()

			assertEquals(JobStatus.QUEUED, jobs.find(job.id)!!.status)
		}
}
