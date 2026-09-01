import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.jvm.tasks.Jar
import org.embeddedt.embeddium.gradle.build.conventions.LWJGLHelper
import org.embeddedt.embeddium.gradle.unimined.ProductionJarHelper
import xyz.wagyourtail.jvmdg.gradle.task.DowngradeJar
import xyz.wagyourtail.jvmdg.gradle.task.ShadeJar
import xyz.wagyourtail.jvmdg.gradle.task.files.DowngradeFiles

plugins {
    id("celeritas.platform-conventions")
    id("celeritas-unimined-plugin")
    id("xyz.wagyourtail.unimined") version "1.3.16-SNAPSHOT"
    id("xyz.wagyourtail.jvmdowngrader") version "1.1.3"
}

group = "org.embeddedt"
version = rootProject.version

data class VersionData(val mcpVersion: String, val forgeVersion: String)

val versionDataMap = mapOf(
        "1.12.2" to VersionData("39-1.12", "14.23.5.2860"),
        "1.10.2" to VersionData("39-1.12", "12.18.3.2511")
)

val minecraftVersion = "1.12.2"

val versionData = versionDataMap.getValue(minecraftVersion)

base.archivesName = "celeritas-forge-${minecraftVersion}"

val modCompileOnly by configurations.creating
configurations.compileOnly.get().extendsFrom(modCompileOnly)
val lwjgl3ifyRuntime by configurations.creating
val commonLwjglCommon = project(":common").sourceSets.getByName("lwjglCommon")
val commonLwjgl2 = project(":common").sourceSets.getByName("lwjgl2")
val commonLwjgl3 = project(":common").sourceSets.getByName("lwjgl3")

if (minecraftVersion == "1.10.2") {
    configurations {
        all {
            resolutionStrategy.force("it.unimi.dsi:fastutil:7.1.0")
            resolutionStrategy.force("com.google.code.gson:gson:2.10.1")
        }
    }
}
unimined.minecraft {
    combineWith(
            project(":common"),
            project(":common").sourceSets.getByName("forge122Common")
    )
    combineWith(
            project(":common-shaders"),
            project(":common-shaders").sourceSets.getByName("main")
    )

    version(minecraftVersion)

    mappings {
        searge()
        mcp("stable", versionData.mcpVersion)
    }

    minecraftForge {
        loader(versionData.forgeVersion)
        mixinConfig("mixins.celeritas.json")
        accessTransformer(rootProject.file("forge122/src/main/resources/META-INF/celeritas_at.cfg"))
    }

    val downgradeClient = tasks.register<DowngradeFiles>("downgradeClient") {
        inputCollection = sourceSet.output.classesDirs + sourceSet.runtimeClasspath
        classpath = files()
    }

    runs.config("client") {
        javaVersion = JavaVersion.VERSION_21
        mainClass = "com.gtnewhorizons.retrofuturabootstrap.Main"
        classpath = lwjgl3ifyRuntime + downgradeClient.get().outputCollection + files(jvmdg.getDowngradedApi(JavaVersion.VERSION_1_8))
        jvmArgs = listOf(
                "-Dfile.encoding=UTF-8",
                "-Djava.system.class.loader=com.gtnewhorizons.retrofuturabootstrap.RfbSystemClassLoader",
                "-Djava.security.manager=allow",
                "--add-opens", "java.base/jdk.internal.loader=ALL-UNNAMED",
                "--add-opens", "java.base/java.net=ALL-UNNAMED",
                "--add-opens", "java.base/java.nio=ALL-UNNAMED",
                "--add-opens", "java.base/java.io=ALL-UNNAMED",
                "--add-opens", "java.base/java.lang=ALL-UNNAMED",
                "--add-opens", "java.base/java.lang.reflect=ALL-UNNAMED",
                "--add-opens", "java.base/java.text=ALL-UNNAMED",
                "--add-opens", "java.base/java.util=ALL-UNNAMED",
                "--add-opens", "java.base/jdk.internal.reflect=ALL-UNNAMED",
                "--add-opens", "java.base/sun.nio.ch=ALL-UNNAMED",
                "--add-opens", "jdk.naming.dns/com.sun.jndi.dns=ALL-UNNAMED,java.naming",
                "--add-opens", "java.desktop/sun.awt=ALL-UNNAMED",
                "--add-opens", "java.desktop/sun.awt.image=ALL-UNNAMED",
                "--add-opens", "java.desktop/com.sun.imageio.plugins.png=ALL-UNNAMED",
                "--add-opens", "jdk.dynalink/jdk.dynalink.beans=ALL-UNNAMED",
                "--add-opens", "java.sql.rowset/javax.sql.rowset.serial=ALL-UNNAMED"
        )
        systemProperty("fml.coreMods.load", "zone.rong.mixinbooter.MixinBooterPlugin,org.taumc.celeritas.core.CeleritasLoadingPlugin")
    }

    runs.config("server") {
        enabled = false
    }

    mods {
        remap(modCompileOnly) {
            // no additional configuration
        }
    }
}

dependencies {
    "shadow"("org.joml:joml:1.10.5")
    "shadow"("org.taumc:glsl-transformation-lib:${rootProject.properties["glsl_transformation_lib_version"]}:fat")
    "shadow"("org.anarres:jcpp:1.4.14")
    implementation("org.joml:joml:1.10.5")
    implementation("zone.rong:mixinbooter:10.6")
    compileOnly("com.gtnewhorizons.retrofuturabootstrap:RetroFuturaBootstrap:1.0.11") {
        exclude(group = "org.apache.logging.log4j")
    }
    lwjgl3ifyRuntime("com.gtnewhorizons.retrofuturabootstrap:RetroFuturaBootstrap:1.0.11") {
        exclude(group = "org.apache.logging.log4j")
    }
    lwjgl3ifyRuntime("org.taumc:lwjgl3ify:d6af8e7:dev") {
        isTransitive = false
    }
    lwjgl3ifyRuntime("org.taumc:lwjgl3ify:d6af8e7:forgePatches") {
        isTransitive = false
    }
    modCompileOnly("maven.modrinth:fluidlogged-api:3.0.6")
    modCompileOnly("maven.modrinth:distanthorizonsapi:3.0.0")
}

sourceSets {
    main {
        java.srcDir("src/shaders/java")
        resources.srcDir("src/shaders/resources")
        compileClasspath += commonLwjglCommon.output
        runtimeClasspath += commonLwjglCommon.output
    }
}

tasks.named<Jar>("jar") {
    from(commonLwjglCommon.output, commonLwjgl2.output, commonLwjgl3.output)
}

tasks.named("preRunClient") {
    dependsOn("downgradeClient")
}

LWJGLHelper.addLwjgl3(project, lwjgl3ifyRuntime.name)
LWJGLHelper.addLwjgl3(project, "compileOnly")

jvmdg.downgradeTo = JavaVersion.VERSION_1_8

ProductionJarHelper.configureProcessedResources(project)
ProductionJarHelper.setupLegacyFMLManifest(project)
ProductionJarHelper.createShadowRemapJar(project)

val shadowRemapJar = tasks.named<ShadowJar>("shadowRemapJar") {
    archiveClassifier.set("pre-downgrade")
    relocate("org.slf4j", "org.taumc.celeritas.impl.shadow.slf4j")
}

val benchmarkGitRevision = providers.exec {
    commandLine("git", "rev-parse", "HEAD")
}.standardOutput.asText.map(String::trim)
val benchmarkGitDirty = providers.exec {
    commandLine("git", "status", "--porcelain")
}.standardOutput.asText.map { it.isNotBlank().toString() }

tasks.withType<Jar>().configureEach {
    inputs.property("celeritasGitRevision", benchmarkGitRevision)
    inputs.property("celeritasGitDirty", benchmarkGitDirty)
    manifest.attributes(
            "Celeritas-Git-Revision" to benchmarkGitRevision.get(),
            "Celeritas-Git-Dirty" to benchmarkGitDirty.get()
    )
}

val downgradeShadowRemapJar = tasks.register<DowngradeJar>("downgradeShadowRemapJar") {
    inputFile = shadowRemapJar.get().archiveFile
    archiveClassifier.set("post-downgrade")
}

val shadeDowngradedShadowRemapJar = tasks.register<ShadeJar>("shadeDowngradedShadowRemapJar") {
    inputFile = downgradeShadowRemapJar.get().archiveFile
    archiveClassifier.set("")
}

val prismJar = tasks.register<Copy>("prismJar") {
    from(shadeDowngradedShadowRemapJar.get().archiveFile) {
        rename { "${base.archivesName.get()}-prism.jar" }
    }
    into(project(":forge122").layout.buildDirectory.dir("libs"))
}

tasks.register("packageJar", Copy::class) {
    dependsOn(prismJar)
    from(shadeDowngradedShadowRemapJar.get().archiveFile)
    into("${rootProject.layout.buildDirectory.get()}/libs/${project.version}")
}
