plugins {
    id("dev.kikugie.stonecutter")
    id("net.neoforged.moddev.legacyforge") version "2.0.151" apply false
    id("net.neoforged.moddev") version "2.0.151" apply false
    id("net.fabricmc.fabric-loom-remap") version "1.20.2" apply false
    id("me.modmuss50.mod-publish-plugin") version "2.2.1"
}

stonecutter active "1.20.1-forge"

stonecutter parameters {
    constants.match(node.metadata.project.substringAfterLast('-'), "forge", "fabric", "neoforge")
}

/*
 * Uploads: `portkit release` checks the jars and puts them in build/libs, publishMods sends those files.
 * A dry run (files go to build/publishMods) unless -PpublishForReal; the tokens come from the environment.
 * A site without a project id in gradle.properties is left out.
 */
publishMods {
    fun text(name: String) = (findProperty(name) as String? ?: "").trim()
    val modVersion = text("mod_version")
    dryRun = !hasProperty("publishForReal")
    type = STABLE
    version = modVersion
    changelog = providers.fileContents(layout.projectDirectory.file("CHANGELOG.md")).asText.map {
        it.replace("\r\n", "\n").substringAfter("\n## $modVersion", "").substringAfter('\n').substringBefore("\n## ").trim()
    }

    val jars = file("versions").listFiles()!!.filter { it.resolve("gradle.properties").exists() }.sorted().map { dir ->
        val target = dir.name
        val loader = target.substringAfterLast('-')
        val props = java.util.Properties().apply { dir.resolve("gradle.properties").inputStream().use { load(it) } }
        val jar = layout.projectDirectory.file("build/libs/${text("mod_id")}-$modVersion-mc${target.substringBeforeLast('-')}-$loader.jar")
        val games = props.getProperty("publish_minecraft").split(',').map { it.trim() }
        val needs = (props.getProperty("publish_requires") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val title = "${text("mod_name")} $modVersion (${loader.replaceFirstChar { it.uppercase() }.replace("Neoforge", "NeoForge")} ${games.first()})"
        if (text("publish_modrinth_id").isNotEmpty()) modrinth("modrinth-$target") {
            projectId = text("publish_modrinth_id")
            accessToken = providers.environmentVariable("MODRINTH_TOKEN")
            file = jar
            displayName = title
            version = "$modVersion-mc$target"
            modLoaders.add(loader)
            minecraftVersions.addAll(games)
            needs.forEach { requires(it) }
        }
        if (text("publish_curseforge_id").isNotEmpty()) curseforge("curseforge-$target") {
            projectId = text("publish_curseforge_id")
            accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
            file = jar
            displayName = title
            modLoaders.add(loader)
            minecraftVersions.addAll(games)
            client = true
            needs.forEach { requires(it) }
        }
        jar
    }
    if (text("publish_github").isNotEmpty()) github {
        repository = text("publish_github")
        accessToken = providers.environmentVariable("GITHUB_TOKEN")
        commitish = "main"
        tagName = "v$modVersion"
        displayName = "${text("mod_name")} $modVersion"
        file = jars.first()
        additionalFiles.from(jars.drop(1))
    }
}
