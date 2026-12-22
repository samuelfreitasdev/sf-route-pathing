package br.com.sf.route.repository

import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.job.RouteJob
import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.plan.RoutePlan
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class RepositoryTest {
	private val request =
		RouteRequest(
			listOf(Coordinate(-3.75, -38.54), Coordinate(-3.74, -38.53)),
			Vehicle.TRUCK,
			listOf(Area(listOf(Coordinate(-3.7, -38.5), Coordinate(-3.7, -38.4), Coordinate(-3.6, -38.4)))),
		)
	private val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)

	@Test
	fun `a kept route comes back as it was, only to its own source`() =
		runBlocking {
			val plans = JooqRoutePlanRepository(TestDatabase.db)
			val route = Route(request.points, listOf(Leg(1500.5, 120.25)), "abc123")
			val plan = RoutePlan(UUID.randomUUID(), "plans-test", "graphhopper", request, route, now)

			plans.save(plan)

			assertEquals(plan, plans.find("plans-test", plan.id))
			assertEquals(listOf(plan), plans.list("plans-test", null, 10))
			assertEquals(emptyList<RoutePlan>(), plans.list("plans-test", now, 10))
			assertEquals(null, plans.find("somebody-else", plan.id))
		}

	@Test
	fun `a job is claimed by one worker only, and follows its life`() =
		runBlocking {
			val jobs = JooqRouteJobRepository(TestDatabase.db)
			val job = RouteJob(UUID.randomUUID(), "jobs-test", request, listOf("haversine"), JobStatus.QUEUED, createdAt = now, updatedAt = now)
			jobs.create(job)
			assertEquals(job, jobs.find(job.id))

			assertEquals(1, jobs.claim(job.id, now.plusSeconds(30))?.attempts)
			assertEquals(null, jobs.claim(job.id, now.plusSeconds(30)))
			assertEquals(true, jobs.renewLease(job.id, now.minusSeconds(1)))
			assertEquals(listOf(job.id), jobs.expiredLeases(now).map { it.id })

			val plan = UUID.randomUUID()
			jobs.finish(job.id, JobStatus.DONE, listOf(plan), null)

			assertEquals(listOf(plan), jobs.find(job.id)?.planIds)
			assertEquals(false, jobs.cancel(job.id))
			assertEquals(false, jobs.renewLease(job.id, now))
		}
}
