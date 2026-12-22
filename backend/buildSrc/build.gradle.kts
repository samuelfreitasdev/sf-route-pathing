plugins {
	`kotlin-dsl`
}

repositories {
	mavenCentral()
	gradlePluginPortal()
}

dependencies {
	// makes the `libs` accessor usable inside the convention plugins
	implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))

	implementation(libs.gradleplugin.kotlin)
	implementation(libs.gradleplugin.kotlin.allopen)
	implementation(libs.gradleplugin.spotless)
}
