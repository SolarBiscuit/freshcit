pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie" }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

rootProject.name = "freshcit"

stonecutter {
    create(rootProject) {
        // One Gradle project per target, "<minecraft>-<loader>", built by build.<loader>.gradle.kts.
        fun match(minecraft: String, vararg loaders: String) = loaders.forEach {
            version("$minecraft-$it", minecraft).buildscript = "build.$it.gradle.kts"
        }
        match("1.20.1", "forge", "fabric")
        match("1.21.1", "fabric", "neoforge")
        vcsVersion = "1.20.1-forge"
    }
}
