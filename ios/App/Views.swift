import MapKit
import SwiftUI
import TrackKit

/// The list of trips, or the recording while one is on: recording is the only thing that matters then.
struct RootView: View {
	@Environment(Recorder.self) private var recorder

	var body: some View {
		NavigationStack {
			Group {
				if recorder.current == nil { TripListView() } else { RecordingView() }
			}
			.alert("Could not use the trip files.", isPresented: Bindable(recorder).failed) {}
		}
		.sensoryFeedback(trigger: recorder.current == nil) { _, stopped in stopped ? .stop : .start }
	}
}

private struct TripListView: View {
	@Environment(Recorder.self) private var recorder
	@State private var deleting: Trip?
	@State private var choosing = false

	var body: some View {
		List {
			if recorder.denied {
				Section {
					Label("Location is off for this app. Allow it in Settings to record.", systemImage: "location.slash")
					Button("Open Settings", action: openSettings)
				}
			}
			ForEach(recorder.trips) { trip in
				NavigationLink(value: trip.id) { TripRow(trip: trip) }
					.listRowSeparator(.hidden)
					.listRowBackground(Tile().padding(.horizontal, 12).padding(.vertical, 3))
					.listRowInsets(EdgeInsets(top: 12, leading: 24, bottom: 12, trailing: 24))
					.swipeActions(allowsFullSwipe: false) {
						Button("Delete", systemImage: "trash", role: .destructive) { deleting = trip }
					}
			}
		}
		.listStyle(.plain)
		.scrollContentBackground(.hidden)
		.background(Theme.base100)
		.overlay {
			if recorder.trips.isEmpty && !recorder.denied {
				ContentUnavailableView(
					"No Trips Yet",
					systemImage: "point.topleft.down.to.point.bottomright.curvepath",
					description: Text("Tap Record Trip before you set off.")
				)
			}
		}
		.navigationTitle("Trips")
		.navigationDestination(for: String.self) { id in
			if let trip = recorder.trips.first(where: { $0.id == id }) { TripDetailView(trip: trip) }
		}
		.safeAreaInset(edge: .bottom) {
			VStack(spacing: 8) {
				Button {
					choosing = true
				} label: {
					HStack {
						VehicleLabel(vehicle: recorder.vehicle.valid)
						Spacer()
						Text("Change").foregroundStyle(Color.accentColor)
					}
					.padding(.horizontal, 12)
					.frame(minHeight: 44)
					.background(Tile())
				}
				.buttonStyle(.plain)
				PrimaryButton(title: "Record Trip", icon: "record.circle") { recorder.start() }
			}
			.padding(.horizontal)
			.padding(.bottom, 8)
		}
		.confirmDeletion(of: $deleting) { recorder.delete($0) }
		.sheet(isPresented: $choosing) { VehicleForm() }
	}
}

private struct TripRow: View {
	let trip: Trip

	var body: some View {
		VStack(alignment: .leading, spacing: 4) {
			Text(title(of: trip)).font(.headline)
			Text("\(distanceText(trip.meters)) · \(durationText(trip.duration))")
				.font(.subheadline)
				.foregroundStyle(.secondary)
		}
		.padding(.vertical, 2)
		.accessibilityElement(children: .combine)
	}
}

private struct RecordingView: View {
	@Environment(Recorder.self) private var recorder
	@State private var camera: MapCameraPosition = .userLocation(followsHeading: false, fallback: .automatic)

	var body: some View {
		let trip = recorder.current
		Map(position: $camera) {
			UserAnnotation()
			if let path = trip?.coordinates, path.count > 1 {
				MapPolyline(coordinates: path).stroke(Color.accentColor, style: routeStroke)
			}
		}
		.mapControls {
			MapUserLocationButton()
			MapCompass()
			MapScaleView()
		}
		.safeAreaInset(edge: .bottom) {
			VStack(spacing: 16) {
				if recorder.imprecise {
					Button(action: openSettings) {
						Label("Turn on Precise Location in Settings", systemImage: "exclamationmark.triangle")
							.frame(minHeight: 44)
					}
					.font(.footnote)
				} else if trip?.readings.isEmpty != false {
					HStack(spacing: 8) {
						ProgressView()
						Text("Waiting for GPS…")
					}
					.font(.footnote)
					.foregroundStyle(.secondary)
				}
				StatGrid {
					// counts from the tap on, also while standing still
					Stat(label: "Time") { Text(recorder.started ?? .now, style: .timer) }
					Stat(label: "Distance") { Text(distanceText(trip?.meters ?? 0)) }
					Stat(label: "Speed") { Text(speedText(trip?.readings.last?.speedMetersPerSecond)) }
				}
				PrimaryButton(title: "Stop", icon: "stop.fill", danger: true) { recorder.stop() }
			}
			.card()
		}
		.navigationTitle("Recording")
		.navigationBarTitleDisplayMode(.inline)
	}
}

private struct TripDetailView: View {
	@Environment(Recorder.self) private var recorder
	@Environment(\.dismiss) private var dismiss
	let trip: Trip
	@State private var file: URL?
	@State private var deleting: Trip?

	var body: some View {
		let path = trip.coordinates
		Map {
			if path.count > 1 { MapPolyline(coordinates: path).stroke(Color.accentColor, style: routeStroke) }
			if let start = path.first { Marker("Start", systemImage: "flag", coordinate: start).tint(.green) }
			if path.count > 1, let end = path.last {
				Marker("End", systemImage: "flag.checkered", coordinate: end).tint(.red)
			}
		}
		.safeAreaInset(edge: .bottom) {
			VStack(spacing: 10) {
				if let vehicle = trip.vehicle { VehicleLabel(vehicle: vehicle).font(.subheadline) }
				StatGrid {
					Stat(label: "Time") { Text(durationText(trip.duration)) }
					Stat(label: "Distance") { Text(distanceText(trip.meters)) }
					Stat(label: "Positions") { Text(trip.readings.count, format: .number) }
				}
			}
			.card()
		}
		.navigationTitle(Text(title(of: trip)))
		.navigationBarTitleDisplayMode(.inline)
		.toolbar {
			ToolbarItemGroup(placement: .topBarTrailing) {
				Button("Delete Trip", systemImage: "trash") { deleting = trip }
				if let file {
					ShareLink(item: file) { Label("Export File", systemImage: "square.and.arrow.up") }
				}
			}
		}
		.onAppear { file = recorder.export(trip) }
		.confirmDeletion(of: $deleting) {
			recorder.delete($0)
			dismiss()
		}
	}
}

/// The person tells what they drive: a phone cannot measure it.
private struct VehicleForm: View {
	@Environment(Recorder.self) private var recorder
	@Environment(\.dismiss) private var dismiss

	var body: some View {
		@Bindable var recorder = recorder
		NavigationStack {
			Form {
				Picker("Type", selection: $recorder.vehicle.type) {
					ForEach(Vehicle.Kind.allCases, id: \.self) { Text(name(of: $0)).tag($0) }
				}
				.pickerStyle(.segmented)
				if recorder.vehicle.type != .motorcycle {
					Section {
						MeasureField(label: "Height (m)", value: $recorder.vehicle.heightMeters, range: Vehicle.heights)
						MeasureField(label: "Width (m)", value: $recorder.vehicle.widthMeters, range: Vehicle.widths)
						MeasureField(label: "Weight (t)", value: $recorder.vehicle.weightTons, range: Vehicle.weights)
					} header: {
						Text("Measures")
					} footer: {
						Text(recorder.vehicle.type == .truck
							? "Routes avoid streets too low, narrow or weak. Left empty: 4 m, 3 m and 18 t."
							: "Fill in for a van or a tall load. Left empty, no limit applies.")
					}
				}
			}
			.scrollContentBackground(.hidden)
			.background(Theme.base100)
			.navigationTitle("Vehicle")
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
			}
		}
	}
}

private struct MeasureField: View {
	let label: LocalizedStringKey
	@Binding var value: Double?
	let range: ClosedRange<Double>

	var body: some View {
		VStack(alignment: .leading) {
			LabeledContent(label) {
				TextField("Not set", value: $value, format: .number)
					.keyboardType(.decimalPad)
					.multilineTextAlignment(.trailing)
			}
			if let value, !range.contains(value) {
				Text("Use a value from \(range.lowerBound.formatted()) to \(range.upperBound.formatted()).")
					.font(.footnote)
					.foregroundStyle(Theme.danger)
			}
		}
	}
}

// MARK: - Parts shared by the screens

/// "Truck · 3.2 m · 8 t"
private struct VehicleLabel: View {
	let vehicle: Vehicle

	var body: some View {
		Label {
			Text(([String(localized: name(of: vehicle.type))] + measures).joined(separator: " · "))
		} icon: {
			Image(systemName: icon).foregroundStyle(Color.accentColor)
		}
		.accessibilityElement(children: .combine)
	}

	private var measures: [String] {
		[
			vehicle.heightMeters.map { "\($0.formatted()) m \(String(localized: "high"))" },
			vehicle.widthMeters.map { "\($0.formatted()) m \(String(localized: "wide"))" },
			vehicle.weightTons.map { "\($0.formatted()) t" },
		].compactMap { $0 }
	}

	private var icon: String {
		switch vehicle.type {
		case .car: "car"
		case .motorcycle: "motorcycle"
		case .truck: "truck.box"
		}
	}
}

private func name(of kind: Vehicle.Kind) -> LocalizedStringResource {
	switch kind {
	case .car: "Car"
	case .motorcycle: "Motorcycle"
	case .truck: "Truck"
	}
}

private let routeStroke = StrokeStyle(lineWidth: 6, lineCap: .round, lineJoin: .round)

/// The one main action of a screen, large and within reach of the thumb.
private struct PrimaryButton: View {
	let title: LocalizedStringKey
	let icon: String
	var danger = false
	let action: () -> Void

	var body: some View {
		Button(action: action) {
			Label(title, systemImage: icon).font(.headline)
		}
		.buttonStyle(FilledStyle(danger: danger))
	}
}

/// The web interface's main button: a gradient, or plain red to stop.
private struct FilledStyle: ButtonStyle {
	let danger: Bool

	func makeBody(configuration: Configuration) -> some View {
		configuration.label
			.padding(.vertical, 8)
			.frame(maxWidth: .infinity, minHeight: 50)
			.foregroundStyle(danger ? Theme.dangerContent : Theme.primaryContent)
			.background(
				danger ? AnyShapeStyle(Theme.danger) : AnyShapeStyle(Theme.gradient),
				in: RoundedRectangle(cornerRadius: Theme.fieldRadius)
			)
			.opacity(configuration.isPressed ? 0.7 : 1)
	}
}

/// A bordered box, as the web interface's rows and figures.
private struct Tile: View {
	var body: some View {
		RoundedRectangle(cornerRadius: Theme.boxRadius)
			.fill(Theme.base200.opacity(0.6))
			.strokeBorder(Theme.base300.opacity(0.6))
	}
}

/// Side by side, or one under the other when the person's text size needs it.
private struct StatGrid<Content: View>: View {
	@ViewBuilder let content: Content
	@Environment(\.dynamicTypeSize) private var size
	@Environment(\.verticalSizeClass) private var height

	var body: some View {
		// with the phone on its side there is width to spare and no height
		let layout = size.isAccessibilitySize && height != .compact
			? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
			: AnyLayout(HStackLayout(alignment: .top))
		layout { content }
	}
}

private struct Stat<Value: View>: View {
	let label: LocalizedStringKey
	@ViewBuilder let value: Value

	var body: some View {
		VStack(spacing: 2) {
			Text(label).font(.caption2.weight(.bold)).textCase(.uppercase).tracking(1.2).foregroundStyle(.secondary)
				.lineLimit(1).minimumScaleFactor(0.6)
			value.font(.title2.weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
		}
		.padding(.vertical, 8)
		.padding(.horizontal, 4)
		.frame(maxWidth: .infinity)
		.background(Tile())
		.accessibilityElement(children: .combine)
	}
}

extension View {
	/// A panel floating over the map: the web interface's translucent panel.
	fileprivate func card() -> some View {
		let shape = RoundedRectangle(cornerRadius: Theme.boxRadius)
		return padding(14)
			.frame(maxWidth: .infinity)
			.background(Theme.base100.opacity(0.8), in: shape)
			.background(.ultraThinMaterial, in: shape)
			.overlay(shape.strokeBorder(Color.accentColor.opacity(0.22)))
			.padding(.horizontal, 12)
			.padding(.bottom, 8)
	}

	/// Deleting cannot be undone, so it is always asked first.
	fileprivate func confirmDeletion(of trip: Binding<Trip?>, delete: @escaping (Trip) -> Void) -> some View {
		confirmationDialog(
			"Delete this trip? This cannot be undone.",
			isPresented: Binding(get: { trip.wrappedValue != nil }, set: { if !$0 { trip.wrappedValue = nil } }),
			titleVisibility: .visible,
			presenting: trip.wrappedValue
		) { found in
			Button("Delete Trip", role: .destructive) { delete(found) }
		}
	}
}

extension Trip {
	fileprivate var coordinates: [CLLocationCoordinate2D] {
		readings.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
	}
}

/// "Today, 11:59", the way people name a recent day.
private func title(of trip: Trip) -> String {
	let formatter = DateFormatter()
	formatter.dateStyle = .medium
	formatter.timeStyle = .short
	formatter.doesRelativeDateFormatting = true
	return formatter.string(from: trip.startedAt ?? .now)
}

/// Kilometers or miles, whichever the person's region uses.
private func distanceText(_ meters: Double) -> String {
	Measurement(value: meters, unit: UnitLength.meters)
		.formatted(.measurement(width: .abbreviated, usage: .road))
}

private func speedText(_ metersPerSecond: Double?) -> String {
	guard let metersPerSecond else { return "–" }
	return Measurement(value: metersPerSecond, unit: UnitSpeed.metersPerSecond)
		.formatted(.measurement(width: .abbreviated, usage: .general, numberFormatStyle: .number.precision(.fractionLength(0))))
}

private func durationText(_ seconds: TimeInterval) -> String {
	Duration.seconds(seconds).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .narrow, maximumUnitCount: 2))
}

@MainActor
private func openSettings() {
	if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
}
