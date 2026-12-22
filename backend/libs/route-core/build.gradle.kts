plugins {
	id("route.base")
	`java-test-fixtures`
}

dependencies {
	testFixturesImplementation(libs.kotlin.coroutines.core)
	testFixturesImplementation(libs.junit.jupiter)
	testFixturesImplementation(libs.kotlin.coroutines.test)
}
