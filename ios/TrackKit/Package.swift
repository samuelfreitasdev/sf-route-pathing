// swift-tools-version: 6.0
import PackageDescription

// What does not need a phone: the recording, its storage and the exported file. Tested on the Mac with `swift test`.
let package = Package(
	name: "TrackKit",
	platforms: [.iOS(.v17), .macOS(.v14)],
	products: [.library(name: "TrackKit", targets: ["TrackKit"])],
	targets: [
		.target(name: "TrackKit"),
		.testTarget(name: "TrackKitTests", dependencies: ["TrackKit"], resources: [.copy("Fixtures")]),
	]
)
