package br.com.sf.route.app.tracks

import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.track.TrackPoint
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.kotlinModule
import tools.jackson.module.kotlin.readValue
import java.io.ByteArrayInputStream
import java.time.Instant
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader

class TrackFileException(
	message: String,
) : RuntimeException(message)

/** A position of the project's own JSON file, also used by the batch call. */
data class TrackPointDto(
	val sequence: Int? = null,
	val latitude: Double,
	val longitude: Double,
	val time: Instant,
	val speedMetersPerSecond: Double? = null,
	val accuracyMeters: Double? = null,
) {
	fun toDomain(position: Int) = TrackPoint(sequence ?: position, latitude, longitude, time, speedMetersPerSecond, accuracyMeters)
}

/** The vehicle a JSON file says made the recording. */
data class DeclaredVehicle(
	val type: String,
	val heightMeters: Double? = null,
	val widthMeters: Double? = null,
	val weightTons: Double? = null,
) {
	fun size() = VehicleSize(heightMeters, widthMeters, weightTons)
}

/** What a file holds. Only the project's JSON declares a vehicle. */
data class TrackContent(
	val points: List<TrackPoint>,
	val vehicle: DeclaredVehicle? = null,
)

private data class TrackFileDto(
	val version: Int,
	val points: List<TrackPointDto>,
	val vehicle: DeclaredVehicle? = null,
)

/** Reads the two accepted formats: GPX, which most recording apps export, and the project's JSON. */
object TrackFiles {
	private val mapper = jsonMapper { addModule(kotlinModule()) }

	// files come from outside: no document types and no external entities
	private val xml =
		XMLInputFactory.newFactory().apply {
			setProperty(XMLInputFactory.SUPPORT_DTD, false)
			setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
		}

	fun read(content: ByteArray): TrackContent {
		val first = content.firstOrNull { !it.toInt().toChar().isWhitespace() && it >= 0 }
		val found =
			try {
				if (first == '{'.code.toByte()) json(content) else TrackContent(gpx(content))
			} catch (e: TrackFileException) {
				throw e
			} catch (e: Exception) {
				throw TrackFileException("the file is neither a valid GPX nor a valid track JSON")
			}
		if (found.points.isEmpty()) throw TrackFileException("the file has no positions with time")
		return found
	}

	private fun json(content: ByteArray): TrackContent {
		val file = mapper.readValue<TrackFileDto>(content)
		if (file.version != 1) throw TrackFileException("unknown version of the track JSON: ${file.version}")
		return TrackContent(file.points.mapIndexed { index, point -> point.toDomain(index) }, file.vehicle)
	}

	/** Only track points with a time are used. */
	private fun gpx(content: ByteArray): List<TrackPoint> {
		val reader = xml.createXMLStreamReader(ByteArrayInputStream(content))
		val points = mutableListOf<TrackPoint>()
		var isGpx = false
		var position: Pair<Double, Double>? = null
		while (reader.hasNext()) {
			when (reader.next()) {
				XMLStreamConstants.START_ELEMENT -> {
					when (reader.localName) {
						"gpx" -> {
							isGpx = true
						}

						"trkpt" -> {
							position = reader.coordinates()
						}

						"time" -> {
							position?.let { (latitude, longitude) ->
								points += TrackPoint(points.size, latitude, longitude, Instant.parse(reader.elementText.trim()))
							}
						}
					}
				}

				XMLStreamConstants.END_ELEMENT -> {
					if (reader.localName == "trkpt") position = null
				}
			}
		}
		if (!isGpx) throw TrackFileException("the file is neither a valid GPX nor a valid track JSON")
		return points
	}

	private fun XMLStreamReader.coordinates() = getAttributeValue(null, "lat").toDouble() to getAttributeValue(null, "lon").toDouble()
}
