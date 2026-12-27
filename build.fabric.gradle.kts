plugins {
    id("net.fabricmc.fabric-loom-remap")
}
apply(from = rootProject.file("gradle/common.gradle.kts"))

val modId = property("mod_id") as String
@Suppress("UNCHECKED_CAST") val devProperties = extra["devProperties"] as Map<String, String>
@Suppress("UNCHECKED_CAST") val runArgs = extra["runArgs"] as List<String>

loom {
    accessWidenerPath = rootProject.file("src/main/resources/$modId.accesswidener")
    runs {
        named("client") {
            runDir = (extra["runDir"] as File).relativeTo(projectDir).path
            devProperties.forEach { (k, v) -> property(k, v) }
            programArgs(runArgs)
        }
        named("server") {
            runDir = rootProject.file("run-server/${project.name}").relativeTo(projectDir).path
            programArg("--nogui")
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("fabric_loader_version")}")
    modImplementation(fabricApi.module("fabric-model-loading-api-v1", property("fabric_api_version") as String))
}
