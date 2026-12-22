package br.com.sf.route.graph

import com.graphhopper.GraphHopper
import com.graphhopper.config.Profile
import com.graphhopper.util.GHUtility
import com.graphhopper.util.TurnCostsConfig

/** What goes into the graph. Shared by the program that builds it and the one that reads it. */
object GraphDefinition {
	const val CAR = "car"
	const val MOTORCYCLE = "motorcycle"
	const val TRUCK = "truck"

	// osm_way_id keeps the link to OpenStreetMap, needed later to apply observed speeds
	private val encodedValues =
		listOf(
			"car_access",
			"car_average_speed",
			"road_access",
			"road_class",
			"track_type",
			"surface",
			"hgv",
			"max_width",
			"max_height",
			"max_weight",
			"max_weight_except",
			"osm_way_id",
		).joinToString(",")

	private fun profile(
		name: String,
		vehicleTypes: List<String>,
	) = Profile(name)
		.setCustomModel(model(name))
		.setTurnCostsConfig(TurnCostsConfig(vehicleTypes))

	/**
	 * The library's truck refuses every street too narrow, low or weak for one large truck. Those rules are taken out of
	 * the graph and applied to each request, with the measures of the vehicle that asks.
	 */
	private fun model(name: String) =
		GHUtility.loadCustomModelFromJar("$name.json").also { model ->
			if (name != TRUCK) return@also
			val found = model.priority.size
			model.priority.removeIf { "max_width" in it.toString() || "max_weight" in it.toString() }
			check(found - model.priority.size == 2) { "the truck model of the library changed" }
		}

	private fun profiles() =
		listOf(
			profile(CAR, listOf("motorcar", "motor_vehicle")),
			profile(MOTORCYCLE, listOf("motorcycle", "motor_vehicle")),
			profile(TRUCK, listOf("hgv", "motorcar", "motor_vehicle")),
		)

	fun <T : GraphHopper> configure(
		hopper: T,
		location: String,
	): T {
		hopper.setGraphHopperLocation(location)
		hopper.setEncodedValuesString(encodedValues)
		hopper.setProfiles(profiles())
		return hopper
	}

	/** Changes whenever the graph built from the same map file would change. */
	fun fingerprint(): String {
		val models = profiles().joinToString(";") { "${it.name}:${it.customModel}:${it.turnCostsConfig?.vehicleTypes}" }
		return "${graphHopperVersion()}|$encodedValues|$models"
	}

	private fun graphHopperVersion(): String =
		GraphHopper::class.java
			.getResourceAsStream("/META-INF/maven/com.graphhopper/graphhopper-core/pom.properties")
			?.use { stream ->
				java.util
					.Properties()
					.apply { load(stream) }
					.getProperty("version")
			}
			?: error("cannot tell the GraphHopper version")
}
