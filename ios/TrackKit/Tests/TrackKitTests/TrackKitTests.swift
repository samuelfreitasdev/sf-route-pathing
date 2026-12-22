import Foundation
import Testing

@testable import TrackKit

private let start = Date(timeIntervalSince1970: 1_767_618_000)  // 2026-01-05T13:00:00Z

private let sample = Trip(
	id: "20260105-100000",
	readings: [
		Reading(sequence: 0, latitude: -3.75, longitude: -38.54, time: start, speedMetersPerSecond: 8.5, accuracyMeters: 5),
		Reading(sequence: 1, latitude: -3.75, longitude: -38.539, time: start + 13.5, accuracyMeters: 12),
	],
	vehicle: Vehicle(type: .truck, heightMeters: 3.2, widthMeters: 2.5, weightTons: 8))

private func emptyStore() throws -> TripStore {
	try TripStore(folder: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
}

@Test("the exported file is the one the server's tests read")
func exportedFile() throws {
	let url = try #require(Bundle.module.url(forResource: "app-export", withExtension: "json", subdirectory: "Fixtures"))
	let expected = String(decoding: try Data(contentsOf: url), as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)

	#expect(String(decoding: try TrackFile.data(for: sample), as: UTF8.self) == expected)
}

@Test("keeps every reading of a trip, and leaves out a line cut short")
func keepsReadings() throws {
	let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
	let store = try TripStore(folder: folder)
	for reading in sample.readings { try store.append(reading, to: sample.id) }
	try store.setVehicle(sample.vehicle!, of: sample.id)
	let handle = try FileHandle(forWritingTo: folder.appendingPathComponent("\(sample.id).jsonl"))
	try handle.seekToEnd()
	try handle.write(contentsOf: Data("{\"seq".utf8))
	try handle.close()

	#expect(try store.trip(sample.id) == sample)
}

@Test("lists the newest trip first and deletes")
func listsAndDeletes() throws {
	let store = try emptyStore()
	try store.append(sample.readings[0], to: "20260101-000000")
	try store.append(sample.readings[0], to: "20260102-000000")

	#expect(try store.trips().map(\.id) == ["20260102-000000", "20260101-000000"])
	try store.delete("20260102-000000")
	#expect(try store.trips().map(\.id) == ["20260101-000000"])
}

@Test("measures distance and duration")
func measures() {
	#expect(abs(sample.meters - 111) < 1)
	#expect(sample.duration == 13.5)
}

@Test("numbers the readings and drops the useless ones")
func filters() throws {
	let first = try #require(ReadingFilter.reading(since: start, after: nil, latitude: 1, longitude: 2, time: start, speed: -1, accuracy: 5))
	#expect(first.sequence == 0)
	#expect(first.speedMetersPerSecond == nil)
	#expect(ReadingFilter.reading(since: start, after: first, latitude: 1, longitude: 2, time: start + 1, speed: 3, accuracy: 5) == nil)
	#expect(ReadingFilter.reading(since: start, after: first, latitude: 1, longitude: 2, time: start + 5, speed: 3, accuracy: -1) == nil)
	#expect(ReadingFilter.reading(since: start, after: first, latitude: 1, longitude: 2, time: start + 2, speed: 3, accuracy: 5)?.sequence == 1)
}

@Test("drops the position the phone had kept from before the recording started")
func oldPosition() {
	#expect(ReadingFilter.reading(since: start, after: nil, latitude: 1, longitude: 2, time: start - 1, speed: 0, accuracy: 5) == nil)
	#expect(ReadingFilter.reading(since: start, after: nil, latitude: 1, longitude: 2, time: start, speed: 0, accuracy: 5)?.sequence == 0)
}

@Test("remembers the chosen vehicle and keeps only measures the server accepts")
func vehicle() throws {
	let store = try emptyStore()
	#expect(store.vehicle() == Vehicle(type: .car))
	try store.setVehicle(Vehicle(type: .truck, heightMeters: 3.2))
	#expect(store.vehicle() == Vehicle(type: .truck, heightMeters: 3.2))
	#expect(Vehicle(type: .truck, heightMeters: 32, weightTons: 8).valid == Vehicle(type: .truck, weightTons: 8))
	#expect(Vehicle(type: .motorcycle, heightMeters: 2).valid == Vehicle(type: .motorcycle))
}
