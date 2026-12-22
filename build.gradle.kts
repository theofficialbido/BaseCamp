import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(17) }

// The same build number as the phone apps: minutes since 2026-01-01, so every build is newer than the last and the app
// can tell when it was built. Settings compares it with the sources to offer "Update BaseCamp".
val appVersionCode = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()
val appVersionName = "1.2"
// Where the in-app updater looks for releases ("owner/repo"). Forks can build with -PupdateRepo=owner/repo.
val updateRepo = (findProperty("updateRepo") as String?) ?: "theofficialbido/BaseCamp"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.json)
    implementation(libs.poi.ooxml)
    implementation(libs.jackson)
    implementation(libs.jmdns)
    implementation(libs.slf4j.nop)
    implementation(libs.coroutines.swing)
    implementation(libs.jna)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

// Stamps the version and release repo into the app, so they are known even when it is not started from the jpackage launcher.
val buildInfoDir = layout.buildDirectory.dir("generated/buildinfo")
val generateBuildInfo by tasks.registering {
    val out = buildInfoDir
    val v = appVersionName
    val r = updateRepo
    inputs.property("v", v)
    inputs.property("r", r)
    outputs.dir(out)
    doLast {
        val f = out.get().file("basecamp-build.properties").asFile
        f.parentFile.mkdirs()
        f.writeText("version=$v\nupdateRepo=$r\n")
    }
}
tasks.processResources {
    dependsOn(generateBuildInfo)
    from(buildInfoDir)
}

compose.desktop {
    application {
        mainClass = "app.basecamp.MainKt"
        jvmArgs += listOf(
            "-Dbasecamp.build=$appVersionCode", "-Dbasecamp.version=$appVersionName",
            // A single-user dashboard: one GC thread and a capped heap start faster and idle lighter than the G1 defaults.
            "-XX:+UseSerialGC", "-Xms64m", "-Xmx1g", "-Xshare:auto",
        )
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "BaseCamp"
            // The app's own version; Windows installers want three parts.
            packageVersion = (appVersionName.split(".") + listOf("0", "0")).take(3).joinToString(".")
            description = "Desktop hub for the BudgetSync and ToDo phone apps"
            // The packaged runtime is trimmed; the sync server needs the JDK's built-in HTTP server module.
            modules("jdk.httpserver", "java.xml", "java.naming", "java.sql", "java.desktop", "java.logging", "jdk.unsupported")
            windows {
                menuGroup = "BaseCamp"
                shortcut = true
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
