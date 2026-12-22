package br.com.sf.route.repository

import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.track.TrackMatch
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.kotlinModule
import tools.jackson.module.kotlin.readValue

internal object Json {
	private val mapper = jsonMapper { addModule(kotlinModule()) }

	fun write(value: Any): String = mapper.writeValueAsString(value)

	fun points(json: String): List<Coordinate> = mapper.readValue(json)

	fun legs(json: String): List<Leg> = mapper.readValue(json)

	fun areas(json: String): List<Area> = mapper.readValue(json)

	/** Null in rows written before vehicles had measures. */
	fun size(json: String?): VehicleSize = json?.let { mapper.readValue<VehicleSize>(it) } ?: VehicleSize()

	fun strings(json: String): List<String> = mapper.readValue(json)

	fun match(json: String): TrackMatch = mapper.readValue(json)

	fun path(geoJson: String): List<Coordinate> =
		mapper
			.readTree(geoJson)
			.get("coordinates")
			.values()
			.map { Coordinate(it.get(1).asDouble(), it.get(0).asDouble()) }
}
