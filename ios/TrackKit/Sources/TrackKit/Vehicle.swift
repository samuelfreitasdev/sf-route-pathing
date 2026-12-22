/// The vehicle that records, as the person declares it: a phone cannot measure it. The measures decide the streets the
/// system lets it use.
public struct Vehicle: Codable, Equatable, Sendable {
	public enum Kind: String, Codable, CaseIterable, Sendable {
		case car, motorcycle, truck
	}

	public var type: Kind
	public var heightMeters: Double?
	public var widthMeters: Double?
	public var weightTons: Double?

	public init(type: Kind = .car, heightMeters: Double? = nil, widthMeters: Double? = nil, weightTons: Double? = nil) {
		self.type = type
		self.heightMeters = heightMeters
		self.widthMeters = widthMeters
		self.weightTons = weightTons
	}

	/// What the server accepts: measures out of its range are left out, and a motorcycle has none.
	public var valid: Vehicle {
		guard type != .motorcycle else { return Vehicle(type: type) }
		func within(_ value: Double?, _ range: ClosedRange<Double>) -> Double? {
			value.flatMap { range.contains($0) ? $0 : nil }
		}
		return Vehicle(
			type: type,
			heightMeters: within(heightMeters, Vehicle.heights),
			widthMeters: within(widthMeters, Vehicle.widths),
			weightTons: within(weightTons, Vehicle.weights))
	}

	// the same ranges as the server's VehicleSize
	public static let heights = 0.5...6.0
	public static let widths = 0.5...5.0
	public static let weights = 0.1...100.0
}
