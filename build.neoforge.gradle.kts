plugins {
    id("net.neoforged.moddev")
}
apply(from = rootProject.file("gradle/common.gradle.kts"))

val modId = property("mod_id") as String
@Suppress("UNCHECKED_CAST") val devProperties = extra["devProperties"] as Map<String, String>
@Suppress("UNCHECKED_CAST") val runArgs = extra["runArgs"] as List<String>

neoForge {
    version = property("neoforge_version") as String
    mods.register(modId) { sourceSet(sourceSets.main.get()) }
    // Minecraft's registries only start inside the loader here, so the unit tests run in it.
    unitTest {
        enable()
        testedMod = mods.named(modId)
    }
    runs {
        register("client") {
            client()
            gameDirectory = extra["runDir"] as File
            devProperties.forEach { (k, v) -> systemProperty(k, v) }
            programArguments.addAll(runArgs)
        }
        register("server") {
            server()
            gameDirectory = rootProject.file("run-server/${project.name}")
            programArgument("--nogui")
        }
    }
}
