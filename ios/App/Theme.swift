import SwiftUI

/// The look shared with the web interface (web/src/assets/main.css): its light theme when the phone is light, its neon
/// theme when the phone is dark. The colors live in the asset catalog.
enum Theme {
	static let base100 = Color("Base100")
	static let base200 = Color("Base200")
	static let base300 = Color("Base300")
	static let content = Color("Content")
	static let primaryContent = Color("PrimaryContent")
	static let danger = Color("Danger")
	static let dangerContent = Color("DangerContent")
	static let gradient = LinearGradient(
		colors: [.accentColor, Color("Secondary")], startPoint: .leading, endPoint: .trailing)

	// the web theme's corners: 0.5rem for boxes, 0.375rem for buttons
	static let boxRadius: CGFloat = 8
	static let fieldRadius: CGFloat = 6
}
