import Foundation

/// Which positions are worth keeping.
public enum ReadingFilter {
	/// Closer in time than this adds nothing, and keeps about 16 hours within the 5 MB the server accepts.
	public static let minimumInterval: TimeInterval = 2

	/// A negative accuracy or speed is how the phone says "unknown".
	public static func reading(
		after last: Reading?, latitude: Double, longitude: Double, time: Date, speed: Double, accuracy: Double
	) -> Reading? {
		guard accuracy >= 0 else { return nil }
		if let last, time.timeIntervalSince(last.time) < minimumInterval { return nil }
		return Reading(
			sequence: (last?.sequence ?? -1) + 1,
			latitude: latitude,
			longitude: longitude,
			time: time,
			speedMetersPerSecond: speed >= 0 ? speed : nil,
			accuracyMeters: accuracy
		)
	}
}
