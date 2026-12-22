package br.com.sf.route.core.speed

import br.com.sf.route.core.model.Vehicle

interface SpeedRepository {
	/** Every passage kept from the matched recordings. */
	suspend fun observations(): List<Pair<Vehicle, SpeedObservation>>

	/** Keeps the speeds as the newest version. */
	suspend fun publish(
		speeds: List<SegmentSpeed>,
		observations: Int,
	): Calibration

	/** Newest first. The first one is the one in use. */
	suspend fun versions(): List<Calibration>

	suspend fun speeds(version: Int): List<SegmentSpeed>

	/** Removing the version in use brings back the one before it. */
	suspend fun delete(version: Int): Boolean
}

/** A solver that can follow learned speeds instead of the ones of its map. */
interface SpeedAdjustable {
	/** Replaces whatever was in use; an empty list goes back to the map. Answers how many segments it found. */
	suspend fun useSpeeds(
		version: Int,
		speeds: List<SegmentSpeed>,
	): Int
}
