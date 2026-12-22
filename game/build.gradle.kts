plugins {
    id("cn.enaium.fabric-multi-game")
}

fmg {
    common.set(project(":core"))
}

subprojects {
    apply(plugin = "mod-publish")

    repositories {
        maven("https://jitpack.io")
    }

    val minecraftVersion = findProperty("minecraft.version").toString()
    val disableObfuscation = findProperty("fabric.loom.disableObfuscation")?.toString()?.toBoolean() ?: false

    dependencies.add(
        if (disableObfuscation) "implementation" else "modImplementation",
        "cn.enaium:fabric-gui-imgui:${minecraftVersion}+:mc"
    )

    // the plugin declares the whole minor version (26.4.x), the module is tied to the exact version
    val descriptor = minecraftVersion.substringBeforeLast('.').let { "$it.x" }
    tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
        doLast {
            val file = destinationDirectory.get().asFile.resolve("fabric.mod.json")
            if (file.isFile) {
                file.writeText(
                    file.readText().replace("\"minecraft\": \"$descriptor\"", "\"minecraft\": \"$minecraftVersion\"")
                )
            }
        }
    }
}
