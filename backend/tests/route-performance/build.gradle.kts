plugins {
	id("route.base")
	application
}

dependencies {
	implementation(platform(libs.spring.boot.bom))
	implementation(libs.jackson.kotlin)
}

application {
	mainClass = "br.com.sf.route.performance.MainKt"
}

// reports stay under build/, whatever directory Gradle was started from
tasks.named<JavaExec>("run") {
	workingDir = layout.buildDirectory.get().asFile
	doFirst { workingDir.mkdirs() }
}
