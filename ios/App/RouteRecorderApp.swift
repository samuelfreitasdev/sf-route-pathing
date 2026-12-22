import SwiftUI
import TrackKit

@main
struct RouteRecorderApp: App {
	@State private var recorder: Recorder

	init() {
		do {
			let folder = URL.applicationSupportDirectory.appendingPathComponent("trips")
			_recorder = State(initialValue: Recorder(store: try TripStore(folder: folder)))
		} catch {
			// without a place to keep trips there is nothing the app could do
			fatalError("cannot create the trips folder")
		}
	}

	var body: some Scene {
		WindowGroup {
			RootView().environment(recorder).foregroundStyle(Theme.content)
		}
	}
}
