package com.bido.basecamp

import com.bido.budgetsync.helper.TestWorkbook
import com.bido.budgetsync.sync.BudgetSnapshot
import com.bido.budgetsync.sync.ReceiptJson
import com.bido.budgetsync.sync.SnapshotJson
import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncReplyJson
import com.bido.todo.sync.SyncSnapshot
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhoneUpdatesTest {
    private val root = Files.createTempDirectory("phone-updates-test").toFile()
    private val publish = mapOf(PhoneApp.TODO to File(root, "pub-todo"), PhoneApp.BUDGET to File(root, "pub-budget"))
    private val project = File(root, "project").apply { File(this, "app/src/main").mkdirs() }
    private var server: SyncServer? = null

    @AfterTest fun stop() { server?.stop() }

    private fun publishBuild(app: PhoneApp, code: Long, name: String = "1.0") {
        val d = publish.getValue(app).apply { mkdirs() }
        File(d, "app.apk").writeBytes(byteArrayOf(0x50, 0x4B, 3, 4, code.toByte()))
        File(d, "version.json").writeText("""{"versionCode":$code,"versionName":"$name"}""")
    }

    private fun updates(runner: BuildRunner = BuildRunner { _, _ -> error("no build expected") }) =
        PhoneUpdates(File(root, "phone_apps.json"), { publish.getValue(it) }, { project }, runner)

    /** Makes the sources look edited at [code]'s build minute plus [extraMs]. */
    private fun touchSources(code: Long, extraMs: Long) {
        val f = File(project, "app/src/main/Main.kt").apply { writeText("x") }
        f.setLastModified(AppBuild(code, "").builtAt + extraMs)
    }

    @Test fun devVersionComesFromTheSourceNotTheLastBuild() {
        val gradle = File(project, "app/build.gradle.kts")
        gradle.writeText("val appVersionCode = 1\nval appVersionName = \"1.2\"\nandroid { defaultConfig { versionName = appVersionName } }\n")
        assertEquals("1.2", UpdateRules.devVersion(gradle))
        gradle.writeText("android {\n    defaultConfig {\n        versionName = \"0.9\"\n    }\n}\n")
        assertEquals("0.9", UpdateRules.devVersion(gradle))
        assertNull(UpdateRules.devVersion(File(project, "missing.gradle.kts")))

        // a build published earlier does not hide the newer version in the source
        File(project, "app/build.gradle.kts").writeText("val appVersionName = \"1.3\"\n")
        val updates = PhoneUpdates(File(root, "state.json"), { publish.getValue(it) }, { project })
        publish.getValue(PhoneApp.TODO).mkdirs()
        File(publish.getValue(PhoneApp.TODO), "version.json").writeText("""{"versionCode":5,"versionName":"1.1"}""")
        updates.refresh(PhoneApp.TODO)
        assertEquals("1.3", updates.info.getValue(PhoneApp.TODO).devVersion)
        assertEquals("1.1", updates.info.getValue(PhoneApp.TODO).published?.versionName)
    }

    @Test fun statusRules() {
        val phone = PhoneVersion(AppBuild(1000, "1.0"), 0)
        assertEquals(UpdateStatus.NEVER_REPORTED, UpdateRules.status(null, AppBuild(900, ""), null, null))
        assertEquals(UpdateStatus.UP_TO_DATE, UpdateRules.status(phone, AppBuild(1000, ""), AppBuild(1000, "").builtAt + 30_000, null))
        assertEquals(UpdateStatus.OUT_OF_DATE, UpdateRules.status(phone, AppBuild(1001, ""), null, null))
        assertEquals(UpdateStatus.OUT_OF_DATE, UpdateRules.status(phone, null, AppBuild(1000, "").builtAt + 5 * 60_000, null))
        assertEquals(UpdateStatus.SENT, UpdateRules.status(phone, AppBuild(1001, ""), null, 1001))
        assertEquals(UpdateStatus.SENT, UpdateRules.status(null, AppBuild(1001, ""), null, 1001))
    }

    @Test fun offerIsMadeOnlyAfterTheButtonAndEndsWhenThePhoneHasIt() {
        publishBuild(PhoneApp.TODO, 2000, "1.1")
        touchSources(2000, -60_000)
        val u = updates()
        assertNull(u.onPhoneSync(PhoneApp.TODO, 1500, "1.0"), "no offer before Update phone")
        u.refresh(PhoneApp.TODO)
        assertEquals(UpdateStatus.OUT_OF_DATE, u.info.getValue(PhoneApp.TODO).status)

        u.updatePhone(PhoneApp.TODO)
        u.flush()
        assertEquals(2000L, u.info.getValue(PhoneApp.TODO).offered)
        assertEquals(2000L, u.onPhoneSync(PhoneApp.TODO, 1500, "1.0")?.versionCode)

        assertNull(u.onPhoneSync(PhoneApp.TODO, 2000, "1.1"), "the phone updated")
        val i = u.info.getValue(PhoneApp.TODO)
        assertNull(i.offered)
        assertEquals(UpdateStatus.UP_TO_DATE, i.status)

        // remembered across restarts
        assertEquals(2000L, updates().info.getValue(PhoneApp.TODO).phone?.build?.versionCode)
    }

    @Test fun buildsWhenTheSourcesChangedThenOffersTheNewBuild() {
        publishBuild(PhoneApp.TODO, 2000)
        touchSources(2000, 10 * 60_000)
        var builds = 0
        val u = updates { dir, onLine ->
            assertEquals(project, dir)
            builds++
            onLine("BUILD SUCCESSFUL")
            publishBuild(PhoneApp.TODO, 2010, "1.2")
            0
        }
        u.onPhoneSync(PhoneApp.TODO, 2000, "1.1")
        u.updatePhone(PhoneApp.TODO)
        u.flush()
        val i = u.info.getValue(PhoneApp.TODO)
        assertEquals(1, builds)
        assertEquals(2010L, i.offered)
        assertEquals(listOf("BUILD SUCCESSFUL"), i.log)
    }

    @Test fun aFailedBuildOffersNothing() {
        val u = updates { _, onLine -> onLine("FAILURE: compile error"); 1 }
        u.updatePhone(PhoneApp.TODO)
        u.flush()
        val i = u.info.getValue(PhoneApp.TODO)
        assertTrue(i.failed)
        assertNull(i.offered)
        assertNull(i.working)
    }

    @Test fun serverCarriesTheOfferToBothAppsAndServesTheApk() {
        publishBuild(PhoneApp.TODO, 3000, "1.3")
        publishBuild(PhoneApp.BUDGET, 4000, "1.10")
        touchSources(3000, -60_000)
        val u = updates()
        val xlsx = root.toPath().resolve("Budget.xlsx")
        TestWorkbook.create(xlsx, LocalDate.now())
        val budgetDir = root.toPath().resolve("budget-data")
        val svc = BudgetService(xlsx, budgetDir)
        publish.getValue(PhoneApp.BUDGET).copyRecursively(budgetDir.resolve("update").toFile())
        val s = SyncServer(
            0, { "ABCD2345" }, { svc }, {},
            phoneSync = u::onPhoneSync, todoUpdateDir = publish.getValue(PhoneApp.TODO).toPath(),
        ) {}
        s.start()
        server = s
        val base = "http://127.0.0.1:" + s.boundPort
        val http = HttpClient.newHttpClient()
        fun post(path: String, body: String) = http.send(
            HttpRequest.newBuilder(URI(base + path)).signed("POST", path, body.toByteArray())
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString(),
        ).body()
        val today = LocalDate.now().toEpochDay()
        val todo = SyncJson.encode(SyncSnapshot("Pixel", 1, today, 0, emptyList(), null, appVersionCode = 2500, appVersionName = "1.2"))
        val budget = SnapshotJson.encode(BudgetSnapshot(
            device = "Pixel", appVersion = "1.9", appVersionCode = 3500, generatedAt = 1, today = today,
            entries = emptyList(), categories = emptyList(), plans = emptyList(), closings = emptyList(), summary = null,
        ))

        assertNull(SyncReplyJson.decode(post("/api/todo/sync", todo)).update)
        assertNull(ReceiptJson.decode(post("/api/budget/sync", budget)).update)
        assertEquals(2500L, u.info.getValue(PhoneApp.TODO).phone?.build?.versionCode)
        assertEquals(3500L, u.info.getValue(PhoneApp.BUDGET).phone?.build?.versionCode)

        u.updatePhone(PhoneApp.TODO)
        u.updatePhone(PhoneApp.BUDGET)
        u.flush()
        assertEquals(3000L, SyncReplyJson.decode(post("/api/todo/sync", todo)).update?.versionCode)
        assertEquals("1.10", ReceiptJson.decode(post("/api/budget/sync", budget)).update?.versionName)

        val apk = http.send(
            HttpRequest.newBuilder(URI("$base/api/todo/app/apk")).signed("GET", "/api/todo/app/apk", null).build(),
            HttpResponse.BodyHandlers.ofByteArray(),
        )
        assertEquals(200, apk.statusCode())
        assertEquals(File(publish.getValue(PhoneApp.TODO), "app.apk").readBytes().toList(), apk.body().toList())
    }

    private fun HttpRequest.Builder.signed(method: String, path: String, body: ByteArray?) = apply {
        RequestSigner.headers("ABCD2345", method, path, body).forEach { (k, v) -> header(k, v) }
    }

    @Test fun versionFieldsRoundTripAndOldJsonStillDecodes() {
        val s = SyncSnapshot("Pixel", 1, 2, 0, emptyList(), null, appVersionCode = 123, appVersionName = "1.4")
        assertEquals(s, SyncJson.decode(SyncJson.encode(s)))
        val old = """{"version":1,"device":"p","generatedAt":1,"today":2,"tasks":[],"plan":null}"""
        assertEquals(0L, SyncJson.decode(old).appVersionCode)
        assertNull(SyncReplyJson.decode("""{"ok":true,"tasks":3}""").update)
    }
}
