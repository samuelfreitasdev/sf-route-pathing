import Foundation

/// One position, with the names the server reads.
public struct Reading: Codable, Equatable, Sendable {
	public var sequence: Int
	public var latitude: Double
	public var longitude: Double
	public var time: Date
	public var speedMetersPerSecond: Double?
	public var accuracyMeters: Double?

	public init(
		sequence: Int, latitude: Double, longitude: Double, time: Date,
		speedMetersPerSecond: Double? = nil, accuracyMeters: Double? = nil
	) {
		self.sequence = sequence
		self.latitude = latitude
		self.longitude = longitude
		self.time = time
		self.speedMetersPerSecond = speedMetersPerSecond
		self.accuracyMeters = accuracyMeters
	}
}

public struct Trip: Identifiable, Equatable, Sendable {
	/// When the recording started, which also names its file.
	public let id: String
	public var readings: [Reading]
	/// Nil in trips recorded before vehicles were declared.
	public var vehicle: Vehicle?

	public init(id: String, readings: [Reading], vehicle: Vehicle? = nil) {
		self.id = id
		self.readings = readings
		self.vehicle = vehicle
	}

	public var startedAt: Date? { readings.first?.time }

	public var duration: TimeInterval {
		guard let first = readings.first, let last = readings.last else { return 0 }
		return last.time.timeIntervalSince(first.time)
	}

	public var meters: Double {
		zip(readings, readings.dropFirst()).reduce(0) { $0 + distance($1.0, $1.1) }
	}
}

/// Meters between two positions (haversine formula).
func distance(_ a: Reading, _ b: Reading) -> Double {
	let radians = Double.pi / 180
	let dLat = sin((b.latitude - a.latitude) * radians / 2)
	let dLon = sin((b.longitude - a.longitude) * radians / 2)
	let h = dLat * dLat + cos(a.latitude * radians) * cos(b.latitude * radians) * dLon * dLon
	return 2 * 6_371_000 * asin(min(1, h.squareRoot()))
}
