plugins {
    id("net.neoforged.moddev.legacyforge")
}
apply(from = rootProject.file("gradle/common.gradle.kts"))

val modId = property("mod_id") as String
@Suppress("UNCHECKED_CAST") val devProperties = extra["devProperties"] as Map<String, String>
@Suppress("UNCHECKED_CAST") val runArgs = extra["runArgs"] as List<String>

legacyForge {
    version = "${sc.current.version}-${property("forge_version")}"
    mods.register(modId) { sourceSet(sourceSets.main.get()) }
    addModdingDependenciesTo(sourceSets.test.get())
    runs {
        register("client") {
            client()
            gameDirectory = extra["runDir"] as File
            devProperties.forEach { (k, v) -> systemProperty(k, v) }
            programArguments.addAll(runArgs)
        }
        // Checks the mod is inert on a dedicated server (it is client only).
        register("server") {
            server()
            gameDirectory = rootProject.file("run-server/${project.name}")
            programArgument("--nogui")
        }
    }
}

mixin {
    add(sourceSets.main.get(), "$modId.refmap.json")
    config("$modId.mixins.json")
    config("$modId.forge.mixins.json")
}

// libs/ holds other mods' jars, used in dev runs only and never bundled.
repositories { flatDir { dirs(rootProject.file("libs")) } }

dependencies {
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
    // -PwithModernFix: test against ModernFix dynamic resources (the RatPack setting).
    if (hasProperty("withModernFix")) modRuntimeOnly("local:modernfix-forge:5.27.89+mc1.20.1")
    // -PwithCitReforged -PwithoutMod: the CIT Reforged ratpatch jar, for comparisons.
    if (hasProperty("withCitReforged")) modRuntimeOnly("local:citreforged-mc1.20.1:${findProperty("reforgedVersion") ?: "1.0.5-ratpatch"}")
}

tasks.jar { manifest.attributes("MixinConfigs" to "$modId.mixins.json,$modId.forge.mixins.json") }
