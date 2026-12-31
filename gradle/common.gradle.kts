/*
 * What every target shares. Applied by build.forge, build.fabric and build.neoforge.gradle.kts, which only hold what
 * their loader needs. A target is a Gradle project named "<minecraft>-<loader>"; its own values are in
 * versions/<target>/gradle.properties, the mod's in the root gradle.properties.
 */
val loaders = listOf("forge", "fabric", "neoforge")
val loader = project.name.substringAfterLast('-')
val mc = project.name.substringBeforeLast('-')
val others = loaders - loader
fun prop(name: String) = project.property(name) as String
fun has(name: String) = project.hasProperty(name)
val modId = prop("mod_id")
val javaVersion = prop("java_version").toInt()

version = "${prop("mod_version")}-mc$mc-$loader"
// -PdevJar: a jar that also holds the self-test, to run it on a real install. Never released.
val devJar = has("devJar")
configure<BasePluginExtension> { archivesName = if (devJar) "$modId-dev" else modId }
configure<JavaPluginExtension> { toolchain.languageVersion = JavaLanguageVersion.of(javaVersion) }

// Dev runs. -PselfTest: the in-game self-test. -Pbench=<label> [-PbenchQuick]: writes run/<target>/bench-<label>.json (normally through tools/bench.py).
extra["devProperties"] = buildMap {
    if (has("selfTest")) put("$modId.selftest", "true")
    if (has("bench")) put("$modId.bench", prop("bench"))
    if (has("benchQuick")) put("$modId.bench.quick", "true")
    // -Pdev.<name>=<value>: any other switch of the mod's dev tools, as system property <mod id>.<name>.
    gradle.startParameter.projectProperties.filterKeys { it.startsWith("dev.") }.forEach { (k, v) -> put("$modId.${k.removePrefix("dev.")}", v) }
}
extra["runDir"] = rootProject.file("run/${project.name}")
extra["runArgs"] = listOf("--resourcePackDir", rootProject.file("run/resourcepacks").path)

// Each target compiles the shared code and its own loader's packages.
configure<SourceSetContainer> {
    named("main") { java { others.forEach { exclude("**/platform/$it/**", "**/mixin/$it/**") } } }
}

dependencies {
    "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.4")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Line numbers stay for crash reports; local variable tables are dropped to keep the jar small.
    if (name == "compileJava") options.debugOptions.debugLevel = "source,lines"
}

tasks.named<ProcessResources>("processResources") {
    val metadata = mapOf("forge" to listOf("META-INF/mods.toml"), "neoforge" to listOf("META-INF/neoforge.mods.toml"),
        "fabric" to listOf("fabric.mod.json", "$modId.accesswidener"))
    others.forEach { other ->
        exclude("$modId.$other.mixins.json")
        exclude(metadata.getValue(other))
    }
    val values = project.properties.filter { (k, v) -> v is String && (k.startsWith("mod_") || k.endsWith("_version") || k.endsWith("_range") || k == "pack_format") }
        .mapValues { it.value as String } + mapOf(
        "loader" to loader,
        // Only Forge 1.20.1 renames at build time through a refmap.
        "mixin_refmap" to if (loader == "forge") "\n  \"refmap\": \"$modId.refmap.json\"," else "",
        "mixins_for_version" to (project.findProperty("mixins_for_version") as String? ?: "").split(' ').filter { it.isNotEmpty() }.joinToString("") { "\n    \"$it\"," })
    inputs.properties(values)
    filesMatching(listOf("META-INF/*.toml", "META-INF/services/*", "fabric.mod.json", "pack.mcmeta", "*.mixins.json")) { expand(values) }
    inputs.property("withoutMod", has("withoutMod")) // or Gradle keeps the files of the last run
    // -PwithoutMod: the mixins are left out, so a run behaves as if the mod were absent (benchmark baselines).
    if (has("withoutMod")) filesMatching("*.mixins.json") { filter { line: String -> if (line.trim().matches(Regex("\"\\w+(Mixin|Accessor)\",?"))) "" else line } }
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_$modId" } }
    from(rootProject.file("NOTICE")) { rename { "NOTICE_$modId" } }
    if (!devJar) exclude("**/dev/**") // the self-test and benchmark
    manifest.attributes(
        "Specification-Title" to modId, "Specification-Vendor" to prop("mod_authors"), "Specification-Version" to "1",
        "Implementation-Title" to prop("mod_name"), "Implementation-Version" to prop("mod_version"), "Implementation-Vendor" to prop("mod_authors"))
}

/** Fails on a mod loader import outside that loader's own packages. */
abstract class CheckLoaderImports : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: DirectoryProperty
    @get:OutputFile abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val packages = mapOf("forge" to "net.minecraftforge.", "fabric" to "net.fabricmc.", "neoforge" to "net.neoforged.")
        val root = sources.get().asFile
        val bad = root.walkTopDown().filter { it.extension == "java" }.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            file.readLines().mapIndexedNotNull { i, line ->
                val used = packages.filterValues { line.contains(it) }.keys.firstOrNull()
                if (used != null && !path.contains("/platform/$used/") && !path.contains("/mixin/$used/")) "$path:${i + 1}: ${line.trim()}" else null
            }
        }.toList()
        report.get().asFile.writeText(bad.joinToString("\n"))
        if (bad.isNotEmpty()) throw GradleException("Loader classes used outside platform.<loader> and mixin.<loader>:\n" + bad.joinToString("\n"))
    }
}
val checkLoaderImports = tasks.register<CheckLoaderImports>("checkLoaderImports") {
    sources = rootProject.file("src/main/java")
    report = layout.buildDirectory.file("checkLoaderImports.txt")
}
tasks.named("check") { dependsOn(checkLoaderImports) }

/** A first options.txt for a target's run folder: test packs on, no first-start screens. */
abstract class PrepareRun : DefaultTask() {
    @get:Internal abstract val template: RegularFileProperty
    @get:Internal abstract val runDir: DirectoryProperty
    /** Packs made for another version. Only those: the game switches off a listed pack that is compatible after all. */
    @get:Internal abstract val incompatible: Property<String>

    @TaskAction
    fun prepare() {
        val options = runDir.get().file("options.txt").asFile
        if (options.exists() || !template.get().asFile.exists()) return
        options.parentFile.mkdirs()
        options.writeText(template.get().asFile.readText().replace("@incompatible@", incompatible.get()))
    }
}
val prepareRun = tasks.register<PrepareRun>("prepareRun") {
    template = rootProject.file("tools/dev-options.txt")
    runDir = rootProject.file("run/${project.name}")
    incompatible = project.findProperty("dev_incompatible_packs") as String? ?: ""
}
tasks.matching { it.name == "runClient" }.configureEach { dependsOn(prepareRun) }
