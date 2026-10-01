import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.tasks.Jar
import org.embeddedt.embeddium.gradle.build.conventions.LWJGLHelper
import org.embeddedt.embeddium.gradle.unimined.ProductionJarHelper

plugins {
    id("celeritas.platform-conventions")
    id("celeritas-unimined-plugin")
    id("xyz.wagyourtail.unimined") version "1.3.16-SNAPSHOT"
}

group = "org.embeddedt"
version = rootProject.version

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

data class VersionData(val mcpVersion: String, val forgeVersion: String)

val versionDataMap = mapOf(
        "1.12.2" to VersionData("39-1.12", "14.23.5.2860"),
        "1.10.2" to VersionData("39-1.12", "12.18.3.2511")
)

val minecraftVersion = "1.12.2"

val versionData = versionDataMap.getValue(minecraftVersion)

base.archivesName = "voxtavium-forge-${minecraftVersion}"

val modCompileOnly by configurations.creating
configurations.compileOnly.get().extendsFrom(modCompileOnly)
val lwjgl3ifyRuntime by configurations.creating
val commonLwjglCommon = project(":common").sourceSets.getByName("lwjglCommon")
val commonLwjgl2 = project(":common").sourceSets.getByName("lwjgl2")
val commonLwjgl3 = project(":common").sourceSets.getByName("lwjgl3")
val bootstrap = sourceSets.create("bootstrap")

tasks.named<JavaCompile>("compileJava") {
    options.release.set(21)
}

val compileShaderTextureImageTest = tasks.register<JavaCompile>("compileShaderTextureImageTest") {
    source("src/shaders/java/org/taumc/celeritas/impl/shaders/ShaderTextureImageReader.java")
    source("src/test/java/org/taumc/celeritas/impl/shaders/ShaderTextureImageReaderTest.java")
    classpath = files()
    destinationDirectory.set(layout.buildDirectory.dir("shaderTextureImageTest"))
    options.release.set(21)
}

tasks.register<JavaExec>("shaderTextureImageTest") {
    dependsOn(compileShaderTextureImageTest)
    classpath = files(compileShaderTextureImageTest.flatMap { it.destinationDirectory })
    mainClass.set("org.taumc.celeritas.impl.shaders.ShaderTextureImageReaderTest")
    systemProperty("java.awt.headless", "true")
}

val compileOptionIdentifierTest = tasks.register<JavaCompile>("compileOptionIdentifierTest") {
    source("src/main/java/org/taumc/celeritas/api/options/OptionIdentifier.java")
    source("src/main/java/org/taumc/celeritas/api/options/structure/StandardOptions.java")
    source("src/main/java/org/taumc/celeritas/impl/util/ResourceLocationUtil.java")
    source("src/test/java/org/taumc/celeritas/api/options/OptionIdentifierTest.java")
    classpath = files(tasks.named<JavaCompile>("compileJava").map { it.classpath })
    destinationDirectory.set(layout.buildDirectory.dir("optionIdentifierTest"))
    options.release.set(21)
}

tasks.register<JavaExec>("optionIdentifierTest") {
    dependsOn(compileOptionIdentifierTest)
    classpath = files(compileOptionIdentifierTest.flatMap { it.destinationDirectory },
            compileOptionIdentifierTest.map { it.classpath })
    mainClass.set("org.taumc.celeritas.api.options.OptionIdentifierTest")
}

// Voxtavium-authored grouped settings regression runner (LGPL-3.0-only).
val compileGroupedSettingsTest = tasks.register<JavaCompile>("compileGroupedSettingsTest") {
    dependsOn(tasks.named("compileJava"))
    source("src/test/java/org/taumc/celeritas/impl/gui/GroupedSettingsTest.java")
    classpath = files(sourceSets.main.get().output, tasks.named<JavaCompile>("compileJava").map { it.classpath })
    destinationDirectory.set(layout.buildDirectory.dir("groupedSettingsTest"))
    options.release.set(21)
}

tasks.register<JavaExec>("groupedSettingsTest") {
    dependsOn(compileGroupedSettingsTest)
    classpath = files(compileGroupedSettingsTest.flatMap { it.destinationDirectory },
            compileGroupedSettingsTest.map { it.classpath })
    mainClass.set("org.taumc.celeritas.impl.gui.GroupedSettingsTest")
}

tasks.named<JavaCompile>(bootstrap.compileJavaTaskName) {
    classpath = files(tasks.named<JavaCompile>("compileJava").map { it.classpath })
    options.release.set(8)
}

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

    runs.config("client") {
        javaVersion = JavaVersion.VERSION_21
        mainClass = "com.gtnewhorizons.retrofuturabootstrap.Main"
        classpath = lwjgl3ifyRuntime + sourceSet.runtimeClasspath + bootstrap.output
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
    from(commonLwjglCommon.output, commonLwjgl2.output, commonLwjgl3.output, bootstrap.output)
    doFirst {
        manifest.attributes.remove("MixinConfigs")
    }
}

LWJGLHelper.addLwjgl3(project, lwjgl3ifyRuntime.name)
LWJGLHelper.addLwjgl3(project, "compileOnly")

ProductionJarHelper.configureProcessedResources(project)
ProductionJarHelper.setupLegacyFMLManifest(project)
ProductionJarHelper.createShadowRemapJar(project)

val shadowRemapJar = tasks.named<ShadowJar>("shadowRemapJar") {
    archiveClassifier.set("")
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
            "Voxtavium-Git-Revision" to benchmarkGitRevision.get(),
            "Voxtavium-Git-Dirty" to benchmarkGitDirty.get(),
            "Celeritas-Git-Revision" to benchmarkGitRevision.get(),
            "Celeritas-Git-Dirty" to benchmarkGitDirty.get()
    )
}

val prismJar = tasks.register<Copy>("prismJar") {
    from(shadowRemapJar.flatMap { it.archiveFile }) {
        rename { "${base.archivesName.get()}-prism.jar" }
    }
    into(project(":forge122").layout.buildDirectory.dir("libs"))
}

tasks.register("packageJar", Copy::class) {
    dependsOn(prismJar, "optionIdentifierTest")
    from(shadowRemapJar.flatMap { it.archiveFile })
    into("${rootProject.layout.buildDirectory.get()}/libs/${project.version}")
}
