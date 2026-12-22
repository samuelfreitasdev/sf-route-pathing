import org.gradle.accessors.dm.LibrariesForLibs
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
	kotlin("jvm")
	id("com.diffplug.spotless")
	jacoco
}

val libs = the<LibrariesForLibs>()
val javaVersion = providers.gradleProperty("javaVersion").get()

repositories {
	mavenCentral()
}

kotlin {
	jvmToolchain(javaVersion.toInt())
	compilerOptions {
		jvmTarget.set(JvmTarget.fromTarget(javaVersion))
		freeCompilerArgs.add("-Xjsr305=strict")
	}
}

jacoco {
	toolVersion = "0.8.14"
}

dependencies {
	implementation(libs.kotlin.logging)
	implementation(libs.kotlin.coroutines.core)

	testImplementation(libs.kotlin.coroutines.test)
	testImplementation(libs.junit.jupiter)
	testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
	useJUnitPlatform()
	finalizedBy("jacocoTestReport")
}

spotless {
	kotlin {
		target("src/**/*.kt")
		ktlint("1.8.0").setEditorConfigPath("${rootProject.projectDir}/../.editorconfig")
	}
	kotlinGradle {
		ktlint("1.8.0").setEditorConfigPath("${rootProject.projectDir}/../.editorconfig")
	}
}
