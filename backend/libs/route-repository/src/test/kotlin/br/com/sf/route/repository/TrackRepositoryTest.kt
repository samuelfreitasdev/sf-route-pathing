package br.com.sf.route.repository

import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackService
import br.com.sf.route.core.track.TrackStatus
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

class TrackRepositoryTest {
	private val points =
		listOf(
			TrackPoint(1, -3.7, -38.5, Instant.parse("2026-01-01T12:00:00Z")),
			TrackPoint(2, -3.7, -38.5, Instant.parse("2026-01-01T12:00:10Z"), accuracyMeters = 900.0),
		)

	@Test
	fun `importing the same file twice adds nothing, and sources do not see each other`() =
		runBlocking {
			val repository = JooqTrackRepository(TestDatabase.db)
			val service = TrackService(repository)

			val first = service.import("tracks-test", Vehicle.CAR, "a", "digest-1", points)
			val again = service.import("tracks-test", Vehicle.CAR, "a", "digest-1", points)

			assertEquals(first.id, again.id)
			assertEquals(2, again.points)
			assertEquals(mapOf("low-accuracy" to 1), again.rejected)
			assertEquals(TrackStatus.COMPLETED, again.status)
			assertEquals(null, repository.find("somebody-else", first.id))
			assertEquals(false, repository.delete("somebody-else", first.id))
			assertEquals(true, repository.delete("tracks-test", first.id))
			assertEquals(emptyList<TrackPoint>(), repository.points(first.id))
		}
}
