package br.com.sf.route.solver.graphhopper

import br.com.sf.route.core.speed.SpeedBand
import com.graphhopper.routing.querygraph.VirtualEdgeIteratorState
import com.graphhopper.util.EdgeIteratorState
import com.graphhopper.util.GHUtility

/** How much faster (above 1) or slower each directed edge of the graph is, for one vehicle and part of the day. */
internal class EdgeFactors(
	private val factors: Map<Int, Double>,
) {
	val highest = factors.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

	val size get() = factors.size

	fun of(
		edge: EdgeIteratorState,
		reverse: Boolean,
		edges: Int,
	): Double {
		val key =
			if (edge.edge < edges) {
				GHUtility.createEdgeKey(edge.edge, edge.get(EdgeIteratorState.REVERSE_STATE))
			} else {
				// a piece of a street cut where a route starts or ends: it follows the street it came from
				val piece = edge as? VirtualEdgeIteratorState ?: edge.detach(false) as VirtualEdgeIteratorState
				piece.originalEdgeKey
			}
		return factors[if (reverse) GHUtility.reverseEdgeKey(key) else key] ?: 1.0
	}
}

/** What is in use. It is never changed, only replaced, so a route being computed sees one version from start to end. */
internal class LearnedSpeeds(
	val version: Int,
	private val tables: Map<Pair<String, SpeedBand>, EdgeFactors>,
) {
	fun table(
		profile: String,
		band: SpeedBand,
	) = tables[profile to band]

	companion object {
		val NONE = LearnedSpeeds(0, emptyMap())
	}
}
