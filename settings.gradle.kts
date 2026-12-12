pluginManagement {
	repositories {
		maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
		mavenCentral()
		gradlePluginPortal()
	}
}

plugins {
	id("dev.kikugie.stonecutter") version "0.9.8"
	// NeoForge's build tools run on the Java its Minecraft version needs, so Gradle downloads that
	// JDK if it can't find one.
	id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// One jar: NeoForge on Minecraft 26.3, built by build.neoforge.gradle.kts in versions/26.3-neoforge.
// Stonecutter only sets up that project now; the source has no version or loader conditions.
stonecutter {
	create(rootProject) {
		version("26.3-neoforge", "26.3").buildscript("build.neoforge.gradle.kts")
		vcsVersion = "26.3-neoforge"
	}
}

rootProject.name = "diorama"

// The API other mods compile against, built once and copied into every version's jar (api/), and
// the addons the game tests install to try it (testaddon/). The Spigot/Paper/Folia plugin that lets
// server plugins drive Diorama clients (bridge/), and an example plugin that uses it (bridge-example/).
include("api", "testaddon", "bridge", "bridge-example")
