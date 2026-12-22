package br.com.sf.route.solver.graphhopper

import br.com.sf.route.core.speed.SpeedBand
import com.graphhopper.GraphHopper
import com.graphhopper.routing.WeightingFactory
import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.EdgeIteratorState

/** Thrown from inside GraphHopper to abandon a computation whose thread was interrupted. */
internal class RoutingInterruptedException : RuntimeException()

/** Name of the request hint saying which part of the day the route is for. */
internal const val BAND_HINT = "speed_band"

private class InterruptibleWeighting(
	private val delegate: Weighting,
) : Weighting by delegate {
	override fun calcEdgeWeight(
		edgeState: EdgeIteratorState,
		reverse: Boolean,
	): Double {
		if (Thread.currentThread().isInterrupted) throw RoutingInterruptedException()
		return delegate.calcEdgeWeight(edgeState, reverse)
	}
}

/**
 * Follows learned speeds. GraphHopper's weight is the time, adjusted by the priority of the street, plus a part that
 * only depends on the distance; only the first one changes with the speed.
 */
private class LearnedWeighting(
	private val delegate: Weighting,
	private val factors: EdgeFactors,
	private val weightPerMeter: Double,
	private val edges: Int,
) : Weighting by delegate {
	override fun calcEdgeWeight(
		edgeState: EdgeIteratorState,
		reverse: Boolean,
	): Double {
		val weight = delegate.calcEdgeWeight(edgeState, reverse)
		val factor = factors.of(edgeState, reverse, edges)
		if (factor == 1.0 || weight.isInfinite()) return weight
		val distancePart = edgeState.distance * weightPerMeter
		return (weight - distancePart) / factor + distancePart
	}

	override fun calcEdgeMillis(
		edgeState: EdgeIteratorState,
		reverse: Boolean,
	): Long = (delegate.calcEdgeMillis(edgeState, reverse) / factors.of(edgeState, reverse, edges)).toLong()

	// the search relies on never being promised less than the truth, and some streets are now faster than the map says
	override fun calcMinWeightPerDistance(): Double = (delegate.calcMinWeightPerDistance() - weightPerMeter) / factors.highest + weightPerMeter
}

/**
 * GraphHopper does not look at thread interrupts while routing, so the weighting does it. It is also where the learned
 * speeds come in, without changing the graph.
 */
internal class InterruptibleGraphHopper : GraphHopper() {
	@Volatile
	var learned = LearnedSpeeds.NONE

	override fun createWeightingFactory(): WeightingFactory {
		val factory = super.createWeightingFactory()
		return WeightingFactory { profile, hints, disableTurnCosts ->
			var weighting = factory.createWeighting(profile, hints, disableTurnCosts)
			val band = hints.getString(BAND_HINT, "")
			val factors = if (band.isEmpty()) null else learned.table(profile.name, SpeedBand.valueOf(band))
			if (factors != null) {
				val weightPerMeter = (profile.customModel?.distanceInfluence ?: 0.0) / 1000
				weighting = LearnedWeighting(weighting, factors, weightPerMeter, baseGraph.edges)
			}
			InterruptibleWeighting(weighting)
		}
	}
}
