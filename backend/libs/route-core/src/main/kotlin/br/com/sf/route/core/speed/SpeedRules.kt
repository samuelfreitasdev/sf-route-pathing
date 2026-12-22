package br.com.sf.route.core.speed

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackRules
import java.time.Duration
import kotlin.math.cos

/** A segment of a matched path, with its shape. */
data class TravelledSegment(
	val segment: RoadSegment,
	val shape: List<Coordinate>,
)

private const val METERS_PER_DEGREE = 111_320.0

/** Readings farther apart than this say nothing about the speed in between. */
private val MAX_GAP = Duration.ofSeconds(60)

/** How far ahead on the path the next reading is looked for, so a street passed twice is not confused. */
private const val LOOK_AHEAD_METERS = 1_000.0

private const val NEAR_METERS = 60.0

/** A reading this close to a junction counts as taken on it. */
private const val AT_JUNCTION_METERS = 2.0
private const val MIN_SPEED = 0.5
private const val MAX_SPEED = 45.0

object SpeedRules {
	/** Limits on how far a learned speed may move from what the map expects. */
	const val MIN_FACTOR = 0.2
	const val MAX_FACTOR = 1.5

	/** A street never seen in a rush hour is still better described by what it does the rest of the day than by the map. */
	fun withRushHours(speeds: List<SegmentSpeed>): List<SegmentSpeed> {
		val known = speeds.mapTo(HashSet()) { Triple(it.segment, it.vehicle, it.band) }
		return speeds +
			speeds.filter { it.band == SpeedBand.OTHER }.flatMap { calm ->
				SpeedBand.entries.filter { Triple(calm.segment, calm.vehicle, it) !in known }.map { calm.copy(band = it) }
			}
	}

	/**
	 * Speeds over each segment the recording went through from end to end. The time at each junction is estimated
	 * between the readings before and after it, placed along the path.
	 */
	fun observe(
		points: List<TrackPoint>,
		path: List<TravelledSegment>,
	): List<SpeedObservation> {
		val shape = mutableListOf<Coordinate>()
		val bounds = mutableListOf<IntRange>()
		for (part in path) {
			val first = if (shape.isEmpty()) 0 else shape.lastIndex
			shape += if (shape.isEmpty()) part.shape else part.shape.drop(1)
			bounds += first..shape.lastIndex
		}
		if (shape.size < 2) return emptyList()
		val along =
			shape
				.zipWithNext {
					a,
					b,
					->
					TrackRules.distance(a.latitude, a.longitude, b.latitude, b.longitude)
				}.runningFold(0.0, Double::plus)
		val placed = place(points, shape, along)

		return path.indices.mapNotNull { index ->
			val start = along[bounds[index].first]
			val end = along[bounds[index].last]
			val enter = timeAt(start, placed) ?: return@mapNotNull null
			val leave = timeAt(end, placed) ?: return@mapNotNull null
			val seconds = leave - enter
			val meters = end - start
			if (seconds <= 0 || meters / seconds !in MIN_SPEED..MAX_SPEED) return@mapNotNull null
			val band =
				SpeedBand.of(
					placed
						.first()
						.first.time
						.plusMillis((enter * 1000).toLong()),
				)
			SpeedObservation(path[index].segment, band, meters, seconds)
		}
	}

	/** Each reading with its distance from the start of the path, never going backwards. */
	private fun place(
		points: List<TrackPoint>,
		shape: List<Coordinate>,
		along: List<Double>,
	): List<Pair<TrackPoint, Double>> {
		var reached = 0.0
		var leg = 0
		return points.mapNotNull { point ->
			var best: Pair<Int, Double>? = null
			var bestAway = NEAR_METERS
			var next = leg
			while (next < shape.lastIndex && along[next] <= reached + LOOK_AHEAD_METERS) {
				val (away, part) = project(point, shape[next], shape[next + 1])
				val at = along[next] + part * (along[next + 1] - along[next])
				if (away < bestAway) {
					best = next to maxOf(at, reached)
					bestAway = away
				}
				next++
			}
			best?.let { (found, at) ->
				leg = found
				reached = at
				point to at
			}
		}
	}

	/** Seconds after the first reading at which the path position was passed, when readings surround it. */
	private fun timeAt(
		position: Double,
		placed: List<Pair<TrackPoint, Double>>,
	): Double? {
		val after = placed.indexOfFirst { it.second >= position - AT_JUNCTION_METERS }
		if (after < 0) return null
		if (after == 0) {
			// a recording that begins on the junction itself
			return if (placed.first().second <= position + AT_JUNCTION_METERS) 0.0 else null
		}
		val (before, from) = placed[after - 1]
		val (next, to) = placed[after]
		val gap = Duration.between(before.time, next.time)
		if (gap > MAX_GAP) return null
		val part = if (to > from) ((position - from) / (to - from)).coerceIn(0.0, 1.0) else 0.0
		return Duration.between(placed.first().first.time, before.time).toMillis() / 1000.0 + part * gap.toMillis() / 1000.0
	}

	/** Distance from the point to the line a-b, and how far along the line the nearest place is, from 0 to 1. */
	private fun project(
		point: TrackPoint,
		a: Coordinate,
		b: Coordinate,
	): Pair<Double, Double> {
		val width = METERS_PER_DEGREE * cos(Math.toRadians(a.latitude))
		val bx = (b.longitude - a.longitude) * width
		val by = (b.latitude - a.latitude) * METERS_PER_DEGREE
		val px = (point.longitude - a.longitude) * width
		val py = (point.latitude - a.latitude) * METERS_PER_DEGREE
		val length = bx * bx + by * by
		val part = if (length == 0.0) 0.0 else ((px * bx + py * by) / length).coerceIn(0.0, 1.0)
		return kotlin.math.hypot(px - part * bx, py - part * by) to part
	}

	/**
	 * One speed per segment, vehicle and part of the day. The median ignores the odd passage that was much slower or
	 * faster, and segments passed fewer than [minSamples] times are left as the map has them.
	 */
	fun aggregate(
		observations: List<Pair<Vehicle, SpeedObservation>>,
		minSamples: Int,
	): List<SegmentSpeed> =
		observations
			.groupBy { (vehicle, seen) -> Triple(seen.segment, vehicle, seen.band) }
			.filterValues { it.size >= minSamples }
			.map { (key, seen) ->
				val speeds = seen.map { it.second.metersPerSecond }.sorted()
				val median = (speeds[(speeds.size - 1) / 2] + speeds[speeds.size / 2]) / 2
				SegmentSpeed(key.first, key.second, key.third, median, seen.size)
			}
}
