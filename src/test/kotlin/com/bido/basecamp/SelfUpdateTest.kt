package com.bido.basecamp

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfUpdateTest {
    private val project = Files.createTempDirectory("self-update-test").toFile()

    @Test fun statusComparesTheRunningBuildWithTheSources() {
        val running = AppBuild(5000, "1.1")
        assertEquals(UpdateStatus.NEVER_REPORTED, DesktopRules.status(null, 1L))
        assertEquals(UpdateStatus.UP_TO_DATE, DesktopRules.status(running, running.builtAt + 30_000))
        assertEquals(UpdateStatus.OUT_OF_DATE, DesktopRules.status(running, running.builtAt + 5 * 60_000))
        assertEquals(UpdateStatus.UP_TO_DATE, DesktopRules.status(running, null))
    }

    @Test fun sourcesAreTheMainCodeAndBuildFilesOnly() {
        assertNull(DesktopRules.sourceChangedAt(project), "not a BaseCamp project")
        val main = File(project, "src/main/kotlin/A.kt").apply { parentFile.mkdirs(); writeText("a"); setLastModified(1_000_000_000_000) }
        File(project, "src/test/kotlin/T.kt").apply { parentFile.mkdirs(); writeText("t"); setLastModified(1_900_000_000_000) }
        assertEquals(main.lastModified(), DesktopRules.sourceChangedAt(project))
        File(project, "build.gradle.kts").apply { writeText("b"); setLastModified(1_500_000_000_000) }
        assertEquals(1_500_000_000_000, DesktopRules.sourceChangedAt(project))
    }

    @Test fun aCopyInTheBuildFolderCannotUpdateItself() {
        assertTrue(DesktopRules.runsFromBuildFolder(File(project, "build/compose/binaries/main/app/BaseCamp/BaseCamp.exe"), project))
        assertFalse(DesktopRules.runsFromBuildFolder(File(project.parentFile, "Programs/BaseCamp/BaseCamp.exe"), project))
        assertFalse(DesktopRules.runsFromBuildFolder(File(project, "buildings/BaseCamp.exe"), project))
    }

    @Test fun theOldToDoDeskDataFolderMovesToBaseCamp() {
        val old = File(project, "ToDoDesk").apply { mkdirs() }
        File(old, "settings.json").writeText("{\"token\":\"ABCD2345\"}")
        File(old, "reviews").mkdirs()
        val new = DataDir.migrated(old, File(project, "BaseCamp"))
        assertEquals("{\"token\":\"ABCD2345\"}", File(new, "settings.json").readText())
        assertTrue(File(new, "reviews").isDirectory)
        assertFalse(old.exists())
    }

    @Test fun migrationMergesIntoAFolderTheInstallerAlreadyCreated() {
        val old = File(project, "ToDoDesk").apply { mkdirs() }
        File(old, "settings.json").writeText("old settings")
        File(old, "install.log").writeText("old log")
        val new = File(project, "BaseCamp").apply { mkdirs() }
        File(new, "install.log").writeText("new log")
        DataDir.migrated(old, new)
        assertEquals("old settings", File(new, "settings.json").readText())
        assertEquals("new log", File(new, "install.log").readText(), "never overwrites")
        // once BaseCamp has its own settings, a leftover old folder is left alone
        File(project, "ToDoDesk").mkdirs()
        File(project, "ToDoDesk/settings.json").writeText("stale")
        DataDir.migrated(File(project, "ToDoDesk"), new)
        assertEquals("old settings", File(new, "settings.json").readText())
    }

    @Test fun theInstallScriptShipsInsideTheApp() {
        val text = assertNotNull(javaClass.getResourceAsStream("/install.ps1")).use { String(it.readBytes()) }
        assertTrue("-WaitPid" in text && "-Launch" in text && "Programs\\BaseCamp" in text)
    }
}
