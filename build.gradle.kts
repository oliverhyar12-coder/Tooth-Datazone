// Only constrain dependencies of the build plugins. These are not Android runtime dependencies.
buildscript {
    dependencies {
        classpath(platform("io.netty:netty-bom:4.1.142.Final"))
        constraints {
            listOf(
                "com.google.guava:guava:33.7.2-jre",
                "org.apache.commons:commons-compress:1.28.0",
                "org.bitbucket.b_c:jose4j:0.9.7",
                "org.bouncycastle:bcpkix-jdk18on:1.87",
                "org.bouncycastle:bcprov-jdk18on:1.87",
                "org.bouncycastle:bcutil-jdk18on:1.87",
                "org.jdom:jdom2:2.0.6.1",
            ).forEach { add("classpath", it) }
        }
    }
}

plugins {
    id("com.android.application") version "8.11.1" apply false
    kotlin("android") version "2.2.21" apply false
    kotlin("jvm") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.4" apply false
    id("com.google.dagger.hilt.android") version "2.57.2" apply false
}

// Keep the build tooling inventory separate from the dependencies that ship in the APK.
tasks.register("buildToolInventory") {
    val inventory = layout.buildDirectory.file("reports/build-tools-maven.txt")
    val classpaths = allprojects.map { it.buildscript.configurations.getByName("classpath") }
    doLast {
        val coordinates = classpaths.flatMap { path ->
            path.incoming.resolutionResult.allComponents.mapNotNull {
                (it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.displayName
            }
        }
        val file = inventory.get().asFile
        file.parentFile.mkdirs()
        file.writeText(coordinates.distinct().sorted().joinToString("\n", postfix = "\n"))
    }
}
