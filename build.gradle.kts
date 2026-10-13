import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.json)
    implementation(libs.coroutines.swing)

    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.bido.tododesk.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "ToDoDesk"
            packageVersion = "1.0.0"
            description = "Progress tracker for the ToDo phone app"
            // The packaged runtime is trimmed; the sync server needs the JDK's built-in HTTP server module.
            modules("jdk.httpserver")
            windows {
                menuGroup = "ToDo"
                shortcut = true
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
