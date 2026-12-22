import CoreLocation
import Observation
import TrackKit

/// Reads the position while the person is recording, and never otherwise.
@MainActor
@Observable
final class Recorder: NSObject, @preconcurrency CLLocationManagerDelegate {
	private let store: TripStore
	private let location = CLLocationManager()

	/// The trip being recorded, or nil.
	private(set) var current: Trip?
	private(set) var trips: [Trip] = []
	private(set) var denied = false
	/// With only an approximate position the server would refuse every reading.
	private(set) var imprecise = false
	/// When the person tapped to record.
	private(set) var started: Date?
	var failed = false
	/// What the next trip is recorded with.
	var vehicle: Vehicle {
		didSet { attempt { try store.setVehicle(vehicle) } }
	}
	private var wanted = false

	init(store: TripStore) {
		self.store = store
		vehicle = store.vehicle()
		super.init()
		location.delegate = self
		location.desiredAccuracy = kCLLocationAccuracyBestForNavigation
		location.distanceFilter = 5
		location.activityType = .automotiveNavigation
		location.pausesLocationUpdatesAutomatically = false
		reload()
	}

	func start() {
		wanted = true
		switch location.authorizationStatus {
		case .notDetermined: location.requestWhenInUseAuthorization()
		case .denied, .restricted: denied = true
		default: begin()
		}
	}

	func stop() {
		wanted = false
		location.stopUpdatingLocation()
		location.allowsBackgroundLocationUpdates = false
		current = nil
		reload()
	}

	private func begin() {
		denied = false
		let trip = Trip(id: TripStore.newID(), readings: [], vehicle: vehicle.valid)
		attempt { try store.setVehicle(vehicle.valid, of: trip.id) }
		current = trip
		started = .now
		location.allowsBackgroundLocationUpdates = true
		location.showsBackgroundLocationIndicator = true
		location.startUpdatingLocation()
	}

	func delete(_ trip: Trip) {
		attempt { try store.delete(trip.id) }
		reload()
	}

	func export(_ trip: Trip) -> URL? {
		do { return try store.export(trip) } catch {
			failed = true
			return nil
		}
	}

	private func reload() {
		attempt { trips = try store.trips().filter { !$0.readings.isEmpty } }
	}

	private func attempt(_ work: () throws -> Void) {
		do { try work() } catch { failed = true }
	}

	func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
		imprecise = manager.accuracyAuthorization == .reducedAccuracy
		switch manager.authorizationStatus {
		case .authorizedAlways, .authorizedWhenInUse:
			denied = false
			if wanted && current == nil { begin() }
		case .denied, .restricted:
			denied = wanted
			stop()
		default: break
		}
	}

	func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
		for found in locations {
			guard var trip = current, let started else { return }
			guard
				let reading = ReadingFilter.reading(
					since: started,
					after: trip.readings.last,
					latitude: found.coordinate.latitude,
					longitude: found.coordinate.longitude,
					time: found.timestamp,
					speed: found.speed,
					accuracy: found.horizontalAccuracy
				)
			else { continue }
			attempt { try store.append(reading, to: trip.id) }
			trip.readings.append(reading)
			current = trip
		}
	}

	func locationManager(_ manager: CLLocationManager, didFailWithError error: any Error) {
		// "unknown location" passes by itself; a refusal arrives as a change of authorization
	}
}
