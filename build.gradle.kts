import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.jvm.tasks.Jar
import java.nio.charset.StandardCharsets

plugins {
    id("net.fabricmc.fabric-loom")
    kotlin("jvm")
    kotlin("plugin.compose")
    `maven-publish`
}

group = property("maven_group") as String
val modVersion = property("mod_version") as String
val minecraftVersion = sc.current.version
val artifactVersion = "$modVersion-$minecraftVersion"
version = artifactVersion

data class BrandSpec(
    val key: String,
    val archiveBaseName: String,
    val displayName: String,
    val compactName: String,
    val splashText: String,
    val legacyGuiName: String,
    val legacyGuiDescription: String,
    val description: String,
    val authors: String,
    val iconPath: String,
    val legacyBackgroundPath: String,
    val menuBackgroundPath: String,
    val githubUrl: String,
    val discordUrl: String,
    val coffeeUrl: String,
)

val brands = mapOf(
    "floyd" to BrandSpec(
        key = "floyd",
        archiveBaseName = "FloydAddons",
        displayName = "Floyd Addons",
        compactName = "FloydAddons",
        splashText = "FloydAddons",
        legacyGuiName = "Floyd GUI",
        legacyGuiDescription = "Customizes and opens the fullscreen Floyd GUI.",
        description = "Floyd Addons - Fabric client module suite (ClickGUI, HUD, ESP, PvP).",
        authors = "Gobs, FloydAddons contributors",
        iconPath = "assets/floydaddons/icons/taskbar_icon_128x128.png",
        legacyBackgroundPath = "textures/gui/floydbg.png",
        menuBackgroundPath = "textures/gui/menu_sun_floyd.png",
        githubUrl = "https://github.com/lunabot9/FloydAddons",
        discordUrl = "https://discord.gg/FLOYD",
        coffeeUrl = "https://buymeacoffee.com/lunabot9",
    ),
    "ginger" to BrandSpec(
        key = "ginger",
        archiveBaseName = "FoidAddons",
        displayName = "Foid Addons",
        compactName = "FoidAddons",
        splashText = "FoidAddons",
        legacyGuiName = "Foid Gui",
        legacyGuiDescription = "Customizes and opens the fullscreen Foid Gui.",
        description = "Foid Addons - Fabric client module suite (ClickGUI, HUD, ESP, PvP).",
        authors = "Gobs, FoidAddons contributors",
        iconPath = "assets/floydaddons/icons/taskbar_icon_128x128.png",
        legacyBackgroundPath = "textures/gui/floydbg.png",
        menuBackgroundPath = "textures/gui/menu_sun_floyd.png",
        githubUrl = "https://github.com/lunabot9/FloydAddons",
        discordUrl = "https://discord.gg/FLOYD",
        coffeeUrl = "https://buymeacoffee.com/lunabot9",
    )
)
val activeBrand = brands[(findProperty("brand") as String?)?.lowercase() ?: "floyd"]
    ?: error("Unknown brand '${findProperty("brand")}'. Expected one of: ${brands.keys.sorted().joinToString(", ")}")

base {
    archivesName.set(activeBrand.archiveBaseName)
}

repositories {
    maven("https://libraries.minecraft.net") {
        // Loom 1.15 otherwise routes all LWJGL artifacts exclusively to Central,
        // which does not host Minecraft 26.2's patched FreeType build.
        name = "MavenCentralLWJGL"
        content { includeModule("org.lwjgl", "lwjgl-freetype") }
    }
    mavenCentral()
    maven("https://repo.polyfrost.org/releases")
    maven("https://redirector.kotlinlang.org/maven/compose-dev")
    maven("https://jitpack.io")
    maven("https://pkgs.dev.azure.com/djtheredstoner/DevAuth/_packaging/public/maven/v1")
    maven("https://api.modrinth.com/maven")
}

val oneConfigApi by configurations.creating { isTransitive = false }
val polyComposeApi by configurations.creating { isTransitive = false }

dependencies {
    // OneConfig draws with PolyCompose, a separate mod since OneConfig 1.9. Nest both upstream
    // distributions for every supported release line and compile against the exact jars they ship;
    // the distributions supply the same classes at runtime.
    val (oneConfigRelease, polyComposeRelease) = when {
        minecraftVersion.startsWith("26.1") -> "Qd6LmysD" to "63MnQ87z" // OneConfig 1.11.2, PolyCompose 3.1.5
        minecraftVersion == "26.2" -> "QcUFSVTn" to "UjZKepCk"
        else -> "bLwmVvHA" to "m4uSNYKb"
    }
    val oneConfigDistribution = "maven.modrinth:oneconfig:$oneConfigRelease"
    val polyComposeDistribution = "maven.modrinth:polycompose:$polyComposeRelease"
    add(oneConfigApi.name, oneConfigDistribution)
    add(polyComposeApi.name, polyComposeDistribution)
    val oneConfigModules = listOf("config", "config-impl", "ui", "ui-compat", "internal", "utils", "hud", "events",
        "design-ui", "design-tokens").map { "META-INF/jars/$it-*.jar" }
    compileOnly(files(provider {
        listOf(oneConfigApi.singleFile) + zipTree(oneConfigApi.singleFile).matching { include(oneConfigModules) }.files
    }))
    // PolyCompose's own platform classes, polycompose-core and the Compose runtime it carries.
    val composeApis = files(provider {
        listOf(polyComposeApi.singleFile) + zipTree(polyComposeApi.singleFile).matching {
            include("META-INF/jars/*.jar")
            exclude("META-INF/jars/fabric-*.jar")
        }.files
    })
    compileOnly(composeApis)
    testImplementation(composeApis)
    listOf(oneConfigDistribution, polyComposeDistribution).forEach { distribution ->
        runtimeOnly(distribution) { isTransitive = false }
        include(distribution) { isTransitive = false }
    }
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")

    runtimeOnly("me.djtheredstoner:DevAuth-fabric:${property("devauth_version")}")

    property("commodore_version").let {
        implementation("com.github.stivais:Commodore:$it")
        include("com.github.stivais:Commodore:$it")
    }

    implementation("club.minnced:java-discord-rpc:v2.0.1")
    include("club.minnced:java-discord-rpc:v2.0.1")
    include("club.minnced:discord-rpc-release:v3.3.0")

    implementation("javazoom:jlayer:1.0.1")
    include("javazoom:jlayer:1.0.1")

    implementation("org.jcodec:jcodec:0.2.5")
    include("org.jcodec:jcodec:0.2.5")
    implementation("org.jcodec:jcodec-javase:0.2.5")
    include("org.jcodec:jcodec-javase:0.2.5")

    compileOnly("maven.modrinth:modmenu:${property("modmenu_version")}")

    property("minecraft_lwjgl_version").let { lwjglVersion ->
        implementation("org.lwjgl:lwjgl-nanovg:$lwjglVersion")
        include("org.lwjgl:lwjgl-nanovg:$lwjglVersion")

        listOf("windows", "windows-arm64", "windows-x86", "linux", "linux-arm64", "macos", "macos-arm64").forEach { os ->
            implementation("org.lwjgl:lwjgl-nanovg:$lwjglVersion:natives-$os")
            include("org.lwjgl:lwjgl-nanovg:$lwjglVersion:natives-$os")
        }
    }

    property("minecraft_lwjgl_version").let { msdfgenVersion ->
        implementation("org.lwjgl:lwjgl-msdfgen:$msdfgenVersion") {
            exclude(group = "org.lwjgl", module = "lwjgl")
        }
        include("org.lwjgl:lwjgl-msdfgen:$msdfgenVersion")

        listOf(
            "natives-macos-arm64",
            "natives-macos",
            "natives-windows",
            "natives-windows-arm64",
            "natives-windows-x86",
            "natives-linux",
            "natives-linux-arm64",
        ).forEach { natives ->
            implementation("org.lwjgl:lwjgl-msdfgen:$msdfgenVersion:$natives") {
                exclude(group = "org.lwjgl", module = "lwjgl")
            }
            include("org.lwjgl:lwjgl-msdfgen:$msdfgenVersion:$natives")
        }
    }

    compileOnly("maven.modrinth:iris:${property("iris")}")
    compileOnly("maven.modrinth:sodium:${property("sodium")}")

    val sodiumRuntimeEnabled = providers.environmentVariable("FLOYDADDONS_SODIUM_RUNTIME")
        .map { it.equals("false", ignoreCase = true).not() }
        .orElse(true)
        .get()
    if (sodiumRuntimeEnabled) {
        runtimeOnly("maven.modrinth:sodium:${property("sodium")}")
    }

    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    runConfigs.named("client") {
        isIdeConfigGenerated = true
        vmArgs(
            listOf(
                "-Xms512M",
                "-Xmx2G",
                "-Dmixin.debug.export=true",
                "-Ddevauth.enabled=${System.getenv("FLOYDADDONS_DEVAUTH") ?: "false"}",
                "-Ddevauth.account=${System.getenv("FLOYDADDONS_DEVAUTH_ACCOUNT") ?: "main"}",
                "-XX:+AllowEnhancedClassRedefinition",
                "-XX:+IgnoreUnrecognizedVMOptions", // AllowEnhancedClassRedefinition is only available on JBR
            )
        )
    }

    runConfigs.named("server") {
        isIdeConfigGenerated = false
    }
}

afterEvaluate {
    loom.runs.named("client") {
        vmArg("-javaagent:${configurations.compileClasspath.get().find { it.name.contains("sponge-mixin") }}")
    }
}

tasks {
    val generatedBrandingDir = layout.buildDirectory.dir("generated/sources/branding/kotlin")
    val generatedBrandingResourcesDir = layout.buildDirectory.dir("generated/resources/branding")

    val generateBrandingSources by registering {
        inputs.property("modVersion", modVersion)
        inputs.property("brandKey", activeBrand.key)
        inputs.property("brandDisplayName", activeBrand.displayName)
        inputs.property("brandCompactName", activeBrand.compactName)
        inputs.property("brandSplashText", activeBrand.splashText)
        inputs.property("brandLegacyGuiName", activeBrand.legacyGuiName)
        inputs.property("brandLegacyGuiDescription", activeBrand.legacyGuiDescription)
        inputs.property("brandDescription", activeBrand.description)
        outputs.dir(generatedBrandingDir)
        doLast {
            val outDir = generatedBrandingDir.get().file("gg/floyd").asFile
            outDir.mkdirs()
            val file = outDir.resolve("Branding.kt")
            file.writeText(
                """
                package gg.floyd

                object Branding {
                    const val FLAVOR = "${activeBrand.key}"
                    const val ARCHIVE_BASE_NAME = "${activeBrand.archiveBaseName}"
                    const val DISPLAY_NAME = "${activeBrand.displayName}"
                    const val COMPACT_NAME = "${activeBrand.compactName}"
                    const val SPLASH_TEXT = "${activeBrand.splashText}"
                    const val LEGACY_GUI_NAME = "${activeBrand.legacyGuiName}"
                    const val LEGACY_GUI_DESCRIPTION = "${activeBrand.legacyGuiDescription}"
                    const val DESCRIPTION = "${activeBrand.description}"
                    const val GITHUB_URL = "${activeBrand.githubUrl}"
                    const val DISCORD_URL = "${activeBrand.discordUrl}"
                    const val COFFEE_URL = "${activeBrand.coffeeUrl}"
                    const val LEGACY_BACKGROUND_PATH = "${activeBrand.legacyBackgroundPath}"
                    const val MENU_BACKGROUND_PATH = "${activeBrand.menuBackgroundPath}"
                    const val COMMUNITY_HEADER = "Join the ${activeBrand.displayName} Community"
                    const val VERSION = "${modVersion}"
                    val IS_GINGER: Boolean get() = FLAVOR == "ginger"
                }
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )
        }
    }

    val generateBrandingResources by registering {
        inputs.property("brandKey", activeBrand.key)
        if (activeBrand.key == "ginger") inputs.dir(rootProject.file("branding/ginger"))
        outputs.dir(generatedBrandingResourcesDir)
        doLast {
            val root = generatedBrandingResourcesDir.get().asFile
            root.deleteRecursively()
            root.mkdirs()
            if (activeBrand.key == "ginger") {
                val sourceDir = rootProject.file("branding/ginger")
                val targetDir = root.resolve("assets/floydaddons")
                targetDir.mkdirs()
                copy {
                    from(sourceDir.resolve("floydbg.png"))
                    into(targetDir.resolve("textures/gui"))
                }
                copy {
                    from(sourceDir.resolve("menu_sun_floyd.png"))
                    into(targetDir.resolve("textures/gui"))
                }
                copy {
                    from(
                        sourceDir.resolve("taskbar_icon_16x16.png"),
                        sourceDir.resolve("taskbar_icon_32x32.png"),
                        sourceDir.resolve("taskbar_icon_48x48.png"),
                        sourceDir.resolve("taskbar_icon_128x128.png"),
                    )
                    into(targetDir.resolve("icons"))
                }
            }
        }
    }

    sourceSets.named("main") {
        kotlin.srcDir(generatedBrandingDir)
    }

    withType<AbstractArchiveTask>().configureEach {
        archiveBaseName.set(activeBrand.archiveBaseName)
        archiveVersion.set(artifactVersion)
    }

    processResources {
        dependsOn(generateBrandingResources)
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        from(generatedBrandingResourcesDir)
        val resourceProps = mapOf(
            "mod_id" to project.property("mod_id").toString(),
            // Keep the in-game mod version release-oriented while the artifact name also
            // identifies which Minecraft version it was compiled against.
            "mod_version" to modVersion,
            "mod_name" to activeBrand.displayName,
            "mod_description" to activeBrand.description,
            "brand_authors" to activeBrand.authors,
            "brand_icon" to activeBrand.iconPath,
            "loader_version" to project.property("loader_version").toString(),
            "fabric_api_version" to project.property("fabric_api_version").toString(),
            "minecraft_version" to minecraftVersion,
            "fabric_kotlin_version" to project.property("fabric_kotlin_version").toString(),
            "swing_mixins" to if (sc.current.parsed >= "26.3")
                "\"accessors.LivingSwingAccessor\",\n    \"accessors.SwingStateAccessor\"," else "",
        )
        inputs.properties(resourceProps)
        inputs.property("renderPearlShaderCompatibility", sc.current.parsed >= "26.3")
        filesMatching(listOf("fabric.mod.json", "floydaddons.mixins.json", "assets/floydaddons/lang/en_us.json")) {
            expand(resourceProps)
        }
        if (sc.current.parsed >= "26.3") {
            filesMatching(listOf("assets/floydaddons/shaders/core/*.vsh", "assets/floydaddons/shaders/core/*.fsh",
                "assets/floydaddons/shaders/post/*.fsh")) {
                val shader = name
                // The landscape is compiled directly by OpenGL; the others go through RenderPearl's SPIR-V compiler.
                if (!shader.startsWith("menu_landscape")) {
                    val vertex = shader.endsWith(".vsh")
                    val msdf = shader.startsWith("msdf_text")
                    val attributes = if (shader.startsWith("lines_aa"))
                        mapOf("Position" to 0, "Color" to 1, "Normal" to 2, "LineWidth" to 3)
                    else mapOf("Position" to 0, "Color" to 1, "UV0" to 2, "UV2" to 3)
                    val varyings = when {
                        msdf -> mapOf("sphericalVertexDistance" to 0, "cylindricalVertexDistance" to 1, "vertexColor" to 2, "texCoord0" to 3)
                        shader.startsWith("esp_preview") -> mapOf("texCoord0" to 0, "vertexColor" to 1)
                        shader.startsWith("lines_aa") -> mapOf("edgePx" to 0, "vHalfPx" to 1, "vColor" to 2)
                        else -> mapOf("f_Color" to 0, "f_Position" to 1, "texCoord" to 0)
                    }
                    val declaration = Regex("^(\\s*)((?:(?:flat|noperspective|smooth)\\s+)?)(in|out)\\s+\\w+\\s+(\\w+)\\s*;")
                    filter { line: String ->
                        var result = line.replace("#moj_import", "#include").replace("gl_VertexID", "gl_VertexIndex")
                        if (result.startsWith("#version")) result = "#version 330\n#extension GL_ARB_separate_shader_objects : require"
                        declaration.find(result)?.let { match ->
                            val direction = match.groupValues[3]
                            val variable = match.groupValues[4]
                            val location = if (vertex && direction == "in") attributes[variable]
                                else if (!vertex && direction == "out") 0 else varyings[variable]
                            require(location != null) { "Unknown shader interface: $shader $variable" }
                            result = result.replaceRange(match.range.first, match.range.first + match.groupValues[1].length,
                                "${match.groupValues[1]}layout(location = $location) ")
                        }
                        result
                    }
                }
            }
        }
    }

    compileKotlin {
        dependsOn(generateBrandingSources)
    }

    named<Jar>("jar") {
        destinationDirectory.set(file("$buildDir/libs"))
        from(listOf("LICENSE", "THIRD_PARTY_NOTICES.md", "PROVENANCE.md")) {
            into("META-INF")
        }
    }

    compileKotlin {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_25
            freeCompilerArgs.add("-Xlambdas=class") //Commodore
        }
    }

    compileJava {
        sourceCompatibility = "25"
        targetCompatibility = "25"
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
    }

}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    workingDir = rootProject.projectDir
    // The capture round-trip test leaves its archive here for external schema-1 readers to validate.
    systemProperty("floydaddons.capture.fixtureDir", layout.buildDirectory.dir("capture-fixtures").get().asFile.absolutePath)
}

// Candidate compatibility artifact: keep the normal distribution available until
// the private UI stack has also passed the Nebula client integration check.
tasks.register<Exec>("isolatedUiJar") {
    group = "build"
    description = "Build a candidate with Floyd-private Compose and OneConfig classes"
    // Newer unobfuscated targets use jar directly; older Loom targets remap it.
    val runtimeJar = provider {
        (tasks.findByName("remapJar") ?: tasks.named("jar").get()) as AbstractArchiveTask
    }
    dependsOn(runtimeJar)
    val sourceJar = runtimeJar.flatMap { it.archiveFile }
    val isolatedJar = layout.buildDirectory.file("libs/${activeBrand.archiveBaseName}-${artifactVersion}-ui-isolated.jar")
    inputs.file(sourceJar)
    inputs.file(rootProject.file("scripts/isolate-ui-libraries.py"))
    outputs.file(isolatedJar)
    doFirst {
        commandLine("python", rootProject.file("scripts/isolate-ui-libraries.py"),
            sourceJar.get().asFile, "--output", isolatedJar.get().asFile)
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
}

tasks.named<Jar>("sourcesJar") {
    dependsOn("generateBrandingSources", "generateBrandingResources")
    from(listOf("LICENSE", "THIRD_PARTY_NOTICES.md", "PROVENANCE.md")) {
        into("META-INF")
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            groupId = "floydaddons"
            artifactId = activeBrand.archiveBaseName
            version = version
            from(components["java"])
        }
    }
}
