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
val appVersionName = "1.1"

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
            packageVersion = "1.0.0"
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
