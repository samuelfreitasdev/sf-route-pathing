import Foundation

/// The project's own JSON file, version 1, imported by `POST /api/v1/tracks/imports`.
public enum TrackFile {
	private struct Content: Codable {
		let version: Int
		let points: [Reading]
		let vehicle: Vehicle?
	}

	private static let time = Date.ISO8601FormatStyle(includingFractionalSeconds: true)

	static var encoder: JSONEncoder {
		let encoder = JSONEncoder()
		encoder.outputFormatting = .sortedKeys
		encoder.dateEncodingStrategy = .custom { date, to in
			var container = to.singleValueContainer()
			try container.encode(date.formatted(time))
		}
		return encoder
	}

	static var decoder: JSONDecoder {
		let decoder = JSONDecoder()
		decoder.dateDecodingStrategy = .custom { from in
			try time.parse(from.singleValueContainer().decode(String.self))
		}
		return decoder
	}

	public static func data(for trip: Trip) throws -> Data {
		try encoder.encode(Content(version: 1, points: trip.readings, vehicle: trip.vehicle))
	}

	public static func name(for trip: Trip) -> String { "trip-\(trip.id).json" }
}
