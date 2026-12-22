import Foundation

/// Trips kept on the phone, one file each with a reading per line, so an app that is closed in the middle of a
/// recording loses nothing already read.
public struct TripStore: Sendable {
	private let folder: URL

	public init(folder: URL) throws {
		self.folder = folder
		try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
		// positions show where someone lives: they stay out of the cloud backup
		var excluded = folder
		var values = URLResourceValues()
		values.isExcludedFromBackup = true
		try excluded.setResourceValues(values)
	}

	/// An identifier for a trip starting now.
	public static func newID(at date: Date = Date()) -> String {
		let format = DateFormatter()
		format.locale = Locale(identifier: "en_US_POSIX")
		format.dateFormat = "yyyyMMdd-HHmmss"
		return format.string(from: date)
	}

	private func file(_ id: String) -> URL { folder.appendingPathComponent("\(id).jsonl") }

	/// The vehicle chosen for the next trips.
	public func vehicle() -> Vehicle { read(folder.appendingPathComponent("vehicle.json")) ?? Vehicle() }

	public func setVehicle(_ vehicle: Vehicle) throws {
		try TrackFile.encoder.encode(vehicle).write(to: folder.appendingPathComponent("vehicle.json"), options: .atomic)
	}

	/// Keeps with a trip the vehicle that records it, whatever is chosen later.
	public func setVehicle(_ vehicle: Vehicle, of id: String) throws {
		try TrackFile.encoder.encode(vehicle).write(to: vehicleFile(id), options: .atomic)
	}

	private func vehicleFile(_ id: String) -> URL { folder.appendingPathComponent("\(id).vehicle.json") }

	private func read(_ url: URL) -> Vehicle? {
		(try? Data(contentsOf: url)).flatMap { try? TrackFile.decoder.decode(Vehicle.self, from: $0) }
	}

	public func append(_ reading: Reading, to id: String) throws {
		var line = try TrackFile.encoder.encode(reading)
		line.append(0x0A)
		let url = file(id)
		if !FileManager.default.fileExists(atPath: url.path) {
			#if os(iOS)
			// readable while the screen is locked, after the first unlock
			try line.write(to: url, options: .completeFileProtectionUntilFirstUserAuthentication)
			#else
			try line.write(to: url)
			#endif
			return
		}
		let handle = try FileHandle(forWritingTo: url)
		defer { try? handle.close() }
		try handle.seekToEnd()
		try handle.write(contentsOf: line)
	}

	public func trip(_ id: String) throws -> Trip {
		let lines = try Data(contentsOf: file(id)).split(separator: 0x0A)
		// a line cut short by a crash is left out
		let readings = lines.compactMap { try? TrackFile.decoder.decode(Reading.self, from: $0) }
		return Trip(id: id, readings: readings, vehicle: read(vehicleFile(id)))
	}

	/// Newest first.
	public func trips() throws -> [Trip] {
		try FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)
			.filter { $0.pathExtension == "jsonl" }
			.map { $0.deletingPathExtension().lastPathComponent }
			.sorted(by: >)
			.map { try trip($0) }
	}

	public func delete(_ id: String) throws {
		try FileManager.default.removeItem(at: file(id))
		if FileManager.default.fileExists(atPath: vehicleFile(id).path) {
			try FileManager.default.removeItem(at: vehicleFile(id))
		}
	}

	/// Writes the file to hand to another program.
	public func export(_ trip: Trip) throws -> URL {
		let url = FileManager.default.temporaryDirectory.appendingPathComponent(TrackFile.name(for: trip))
		try TrackFile.data(for: trip).write(to: url)
		return url
	}
}
