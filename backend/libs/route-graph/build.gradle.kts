plugins {
	id("route.base")
	`java-library`
	`java-test-fixtures`
}

dependencies {
	api(libs.graphhopper.core)
}
