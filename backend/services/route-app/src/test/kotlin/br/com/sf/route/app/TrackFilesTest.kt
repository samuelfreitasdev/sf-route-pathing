package br.com.sf.route.app

import br.com.sf.route.app.tracks.DeclaredVehicle
import br.com.sf.route.app.tracks.TrackFileException
import br.com.sf.route.app.tracks.TrackFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Instant

class TrackFilesTest {
	@Test
	fun `reads the timed track points of a GPX`() {
		val gpx =
			"""<?xml version="1.0"?><gpx><metadata><time>2026-01-01T00:00:00Z</time></metadata><trk><trkseg>
			<trkpt lat="-3.7" lon="-38.5"><ele>10</ele><time>2026-01-01T12:00:00Z</time></trkpt>
			<trkpt lat="-3.8" lon="-38.6"></trkpt></trkseg></trk></gpx>"""

		val points = TrackFiles.read(gpx.toByteArray()).points

		assertEquals(1, points.size)
		assertEquals(-38.5, points.single().longitude)
	}

	@Test
	fun `does not follow entities declared by the file`() {
		val hostile =
			"""<?xml version="1.0"?><!DOCTYPE gpx [<!ENTITY x SYSTEM "file:///etc/hosts">]>
			<gpx><trk><trkseg><trkpt lat="1" lon="1"><time>&x;</time></trkpt></trkseg></trk></gpx>"""

		assertThrows(TrackFileException::class.java) { TrackFiles.read(hostile.toByteArray()) }
	}

	@Test
	fun `reads the file the iOS app exports, keeping every position`() {
		// the app's own tests require its export to be exactly this file
		val exported = File("../../../ios/TrackKit/Tests/TrackKitTests/Fixtures/app-export.json")

		val file = TrackFiles.read(exported.readBytes())
		val points = file.points

		assertEquals(DeclaredVehicle("truck", 3.2, 2.5, 8.0), file.vehicle)
		assertEquals(listOf(0, 1), points.map { it.sequence })
		assertEquals(8.5, points.first().speedMetersPerSecond)
		assertEquals(Instant.parse("2026-01-05T13:00:13.500Z"), points.last().time)
	}

	@Test
	fun `refuses something that is neither GPX nor the project JSON`() {
		assertThrows(TrackFileException::class.java) { TrackFiles.read("name,lat".toByteArray()) }
		assertThrows(TrackFileException::class.java) { TrackFiles.read("""{"version":9,"points":[]}""".toByteArray()) }
	}
}
