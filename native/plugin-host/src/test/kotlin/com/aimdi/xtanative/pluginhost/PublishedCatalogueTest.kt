package com.aimdi.xtanative.pluginhost

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.pluginhost.testplugin.HelloPlugin
import com.aimdi.xtanative.store.StoreDir
import java.io.Closeable
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The plugin catalogue (`plugins.json`), the files it points to, the
 * `xta-plugin.json` inside each and the record kept of an install, as a
 * broken or compromised host (or another program on the desktop) might make
 * them: each way [JsonMutants] changes them, cut short, or something else in
 * their place. Whatever comes, nothing throws, and the store never offers,
 * installs or loads what it should refuse: a file not signed with the app's
 * key, one that says of itself another plugin, version, API or entry class
 * than it is taken for, a plugin for an API outside the ones this app loads,
 * or anything kept outside `plugins/<id>/<version>/`.
 */
class PublishedCatalogueTest {
    /** The plugin APIs the app loads: OLDEST_PLUGIN_API..PLUGIN_API_VERSION as AppPlugins gives them (:ui's, out of this module's reach). */
    private val api = PluginApi((2..18).toSet())
    private val verifier = JarSignatureVerifier(TestKeys.fingerprint(TestKeys.app))

    private companion object {
        fun url(id: String, version: String, extension: String = "jar") = "https://plugins.example/xta-plugin-$id-$version.$extension"

        /** The plugins this host may install: signed with the app's key, for APIs it loads, each saying of itself what the catalogue says. */
        val reddit: ByteArray by lazy { TestKeys.sign(pluginJar("reddit", "1.0.3", 18), TestKeys.app) }
        val stocks: ByteArray by lazy { TestKeys.sign(pluginJar("stocks", "2.0.0", 2), TestKeys.app) }

        /** The files it serves, by URL: the two above, and what must never be installed whatever the catalogue says of it. */
        val served: Map<String, ByteArray> by lazy {
            mapOf(
                url("reddit", "1.0.3") to reddit,
                url("stocks", "2.0.0") to stocks,
                url("future", "1.0.0") to TestKeys.sign(pluginJar("future", "1.0.0", 19), TestKeys.app),
                url("ancient", "1.0.0") to TestKeys.sign(pluginJar("ancient", "1.0.0", 1), TestKeys.app),
                url("evil", "1.0.0") to TestKeys.sign(pluginJar("evil", "1.0.0", 18), TestKeys.other),
                url("plain", "1.0.0") to pluginJar("plain", "1.0.0", 18),
                // The app's own Reddit, offered as another plugin.
                url("twin", "1.0.3") to reddit,
            )
        }

        val trusted: Map<String, ByteArray> by lazy { mapOf("reddit" to reddit, "stocks" to stocks) }

        fun artifact(url: String) = """{"url": "$url", "sha256": "${sha256(served.getValue(url))}", "size": ${served.getValue(url).size}}"""

        /** An entry as tool/plugin_catalogue.py writes one. */
        fun entry(id: String, version: String, apiVersion: Int, category: String, private: Boolean = false, android: Boolean = false): String {
            val apk = if (android) """"android": {"url": "${url(id, version, "apk")}", "sha256": "${"ab".repeat(32)}", "size": 412345}, """ else ""
            return """{"id": "$id", "version": "$version", "apiVersion": $apiVersion, "available": true, "private": $private, "category": "$category",
                "name": {"en": "$id", "de": "$id"}, "description": {"en": "Reads $id", "pt-BR": "Lê $id"}, $apk"desktop": ${artifact(url(id, version))}}"""
        }

        val catalogue: String by lazy {
            val entries = listOf(
                entry("reddit", "1.0.3", 18, "communities", android = true),
                entry("stocks", "2.0.0", 2, "markets", private = true),
                entry("future", "1.0.0", 19, "social"),
                entry("ancient", "1.0.0", 1, "social"),
                entry("evil", "1.0.0", 18, "social"),
                entry("plain", "1.0.0", 18, "social"),
                """{"id": "twin", "version": "1.0.3", "apiVersion": 18, "category": "social", "desktop": ${artifact(url("twin", "1.0.3"))}}""",
            )
            """{"apiVersion": 19, "plugins": [${entries.joinToString(",\n")}]}"""
        }

        val ids = listOf("reddit", "stocks", "future", "ancient", "evil", "plain", "twin")

        private val idShape = "[a-z0-9][a-z0-9_-]{0,63}"
        private val versionShape = "[0-9A-Za-z][0-9A-Za-z._+-]{0,63}"

        /** What may be under `plugins/` after any run: a kept file in its version's folder, or a download that broke off. */
        val keptShape = Regex("""($idShape)/($versionShape)/xta-plugin-\1-\2\.jar|\.downloads/$idShape/$versionShape\.jar\.part""")
    }

    private fun answering(body: String) = object : XHttp {
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = XResponse(200, body)
    }

    private fun manager(dir: File, body: String, files: Map<String, ByteArray> = served) = PluginManager(
        host = HostPlatform.desktop(TestKeys.fingerprint(TestKeys.app), testPluginsHidden),
        api = api,
        directory = File(dir, "plugins"),
        store = StoreDir(File(dir, "store")),
        erase = {},
        catalogueUrl = "https://plugins.example/plugins.json",
        http = answering(body),
        artifacts = FakeArtifacts(files),
        now = { 1_700_000_000_000L },
        showPrivate = true,
    )

    /** The whole number the JSON value [raw] writes, a number or a string holding one; null when it writes none. */
    private fun written(raw: JsonElement?): BigDecimal? =
        (raw as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.toBigDecimalOrNull()?.takeIf { it.signum() == 0 || it.stripTrailingZeros().scale() <= 0 }

    private fun JsonElement?.member(key: String): JsonElement? = (this as? JsonObject)?.get(key)

    /**
     * Why [catalogue], read from [body], says something [body] does not: an
     * entry the document does not hold, an API other than the number it
     * writes, a file other than the one it describes, or one no folder or
     * download could be made of. Null when it says only what is written.
     */
    private fun misread(catalogue: PluginCatalogue, body: String): String? {
        val root = J.parse(body).raw
        val raw = (root.member("plugins") as? JsonArray).orEmpty()
        if (catalogue.entries.map { it.id }.toSet().size != catalogue.entries.size) return "an id listed twice"
        return catalogue.entries.firstNotNullOfOrNull { entry ->
            val candidates = raw.filter { (it.member("id") as? JsonPrimitive)?.content == entry.id && (it.member("version") as? JsonPrimitive)?.content == entry.version }
            val api = BigDecimal(entry.apiVersion)
            val desktop = entry.artifact(PluginPlatform.DESKTOP)
            when {
                !PluginNames.isId(entry.id) || !PluginNames.isVersion(entry.version) -> "${entry.id} ${entry.version} could not be a folder"
                candidates.isEmpty() -> "${entry.id} ${entry.version} is not in the document"
                candidates.none { c ->
                    val own = c.member("apiVersion")?.takeIf { it !is JsonNull }
                    val document = root.member("apiVersion")?.takeIf { it !is JsonNull }
                    written(own ?: document ?: JsonPrimitive(1))?.compareTo(api) == 0
                } -> "${entry.id} read as API ${entry.apiVersion}"
                desktop != null && candidates.none { c ->
                    val file = c.member("desktop")
                    (file.member("url") as? JsonPrimitive)?.content?.trim() == desktop.url &&
                        (file.member("sha256") as? JsonPrimitive)?.content?.trim()?.lowercase() == desktop.sha256 &&
                        written(file.member("size"))?.compareTo(BigDecimal(desktop.size)) == 0
                } -> "${entry.id}'s file read as $desktop"
                desktop != null && (desktop.url.toHttpUrlOrNull()?.let(PluginAddresses::allowed) != true || !Regex("[0-9a-f]{64}").matches(desktop.sha256) || desktop.size <= 0) ->
                    "${entry.id}'s file is $desktop"
                else -> null
            }
        }
    }

    /** Why [state], the store's, offers what it should not; null when it does not. */
    private fun misoffered(state: PluginStoreState): String? = state.plugins.firstNotNullOfOrNull { plugin ->
        val entry = plugin.entry
        when (val status = plugin.status) {
            PluginStatus.Available -> when {
                entry == null || !entry.available || entry.artifact(PluginPlatform.DESKTOP) == null -> "${plugin.id} offered with no file"
                !api.supports(entry.apiVersion) -> "${plugin.id} offered for API ${entry.apiVersion}"
                else -> null
            }
            is PluginStatus.NeedsNewerApp -> "${plugin.id} said to need a newer app for API ${status.apiVersion}".takeIf { status.apiVersion <= api.versions.max() }
            is PluginStatus.Failed -> "${plugin.id}: ${status.reason}".takeIf { status.reason is PluginFailure.StorageFailed }
            else -> null
        }
    }

    /** Why [plugin], as installed under [plugins], should not be; null when it is the app's own file for it, saying what its record says. */
    private fun wronglyInstalled(plugin: InstalledPlugin, plugins: File): String? {
        val file = File(plugins, "${plugin.id}/${plugin.version}/${plugin.fileName}")
        return when {
            !file.canonicalPath.startsWith(plugins.canonicalPath + File.separator) -> "${plugin.id} kept outside its folder: $file"
            trusted[plugin.id]?.contentEquals(file.takeIf { it.isFile }?.readBytes()) != true -> "${plugin.id} ${plugin.version} installed from a file the app did not sign for it"
            verifier.verify(file) != Verdict.Trusted -> "${plugin.id} installed from a file not signed with the app's key"
            PluginManifest.read(file) != PluginManifest(plugin.id, plugin.version, plugin.apiVersion, plugin.entryClass) -> "${plugin.id}'s record is not what its file says: $plugin"
            !api.supports(plugin.apiVersion) -> "${plugin.id} installed for API ${plugin.apiVersion}"
            else -> null
        }
    }

    /** Files under [plugins] that are not where a plugin or its download is kept. */
    private fun strays(plugins: File): List<String> =
        plugins.walk().filter { it.isFile }.map { it.relativeTo(plugins).invariantSeparatorsPath }.filterNot(keptShape::matches).toList()

    /**
     * The store run against [body]: the catalogue read, every plugin it
     * lists and every one this host serves asked for, then what came of it.
     * What should not have happened, or null when nothing did.
     */
    private fun storeRun(body: String, files: Map<String, ByteArray> = served): String? {
        val dir = tempDir("published")
        try {
            val plugins = File(dir, "plugins")
            val manager = manager(dir, body, files)
            return runBlocking {
                val refreshed = manager.refresh()
                val parsed = PluginCatalogue.parse(body)
                if (refreshed != (parsed != null)) return@runBlocking "the catalogue was ${if (refreshed) "read" else "refused"}"
                (manager.state.value.plugins.map { it.id } + ids).distinct().forEach { manager.install(it) }
                misoffered(manager.state.value)
                    ?: manager.installed().firstNotNullOfOrNull { wronglyInstalled(it, plugins) }
                    ?: strays(plugins).firstOrNull()?.let { "a file kept at plugins/$it" }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * Each of [bodies] read as a catalogue, and [throughTheStore] of them,
     * spread over all, run through the store; the changes that threw or did
     * what they should not.
     */
    private fun check(name: String, bodies: List<Pair<String, String>>, throughTheStore: Int) {
        val failures = ArrayList<String>()
        val stride = maxOf(1, (bodies.size + throughTheStore - 1) / throughTheStore)
        val installs = listOf(true to emptyMap<String, InstalledPlugin>(), false to mapOf("reddit" to installedReddit("0.9.0")))
        bodies.forEachIndexed { index, (change, body) ->
            try {
                PluginCatalogue.parse(body)?.let { catalogue ->
                    misread(catalogue, body)?.let { failures += "$name: $change: $it" }
                    installs.forEach { (showPrivate, installed) ->
                        storeListing(catalogue, installed, PluginPlatform.DESKTOP, api, showPrivate)
                        hidesPrivate(catalogue, installed, PluginPlatform.DESKTOP, api, showPrivate)
                        catalogue.entries.forEach { notOfferedBecause(it, PluginPlatform.DESKTOP, api, showPrivate) }
                        catalogue.entries.forEach { entry -> installed.values.forEach { isUpdate(entry, it, PluginPlatform.DESKTOP, api) } }
                        catalogue.entries.forEach { it.name.resolve(Locale.GERMAN); it.description.resolve(Locale.forLanguageTag("pt-BR")) }
                    }
                }
                if (index % stride == 0) storeRun(body)?.let { failures += "$name: $change: $it" }
            } catch (t: Throwable) {
                failures += "$name: $change: threw $t at ${t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative") }}"
            }
        }
        println("$name: ${bodies.size} catalogues read, ${(bodies.size + stride - 1) / stride} through the store")
        assertTrue(failures.isEmpty(), "${failures.size} catalogues failed:\n" + failures.take(25).joinToString("\n"))
    }

    private fun installedReddit(version: String) = InstalledPlugin(
        "reddit", version, 18, HELLO, "xta-plugin-reddit-$version.jar", "ab".repeat(32), 1, 0, PluginCategory.COMMUNITIES, LocalizedText.EMPTY, LocalizedText.EMPTY,
    )

    /** [text] as a broken host answers in its place: cut short, empty, a web page, JSON of another kind, nested past any reader's depth. */
    private fun broken(text: String): List<Pair<String, String>> =
        (1..9).map { text.length * it / 10 }.distinct().map { "cut at $it of ${text.length}" to text.take(it) } + listOf(
            "empty" to "",
            "a web page" to "<!DOCTYPE html><html><body>Rate limited</body></html>",
            "null" to "null",
            "a list" to "[]",
            "nested 100000 deep" to "{\"plugins\":" + "[".repeat(100_000) + "]".repeat(100_000) + "}",
        )

    // ---- the catalogue ----

    @Test
    fun theCatalogueAsCiWritesItIsReadWholeAndInstallsOnlyWhatTheAppSigned() {
        val read = assertNotNull(PluginCatalogue.parse(catalogue))
        assertEquals(19, read.apiVersion)
        assertEquals(ids, read.entries.map { it.id })
        assertEquals(listOf(18, 2, 19, 1, 18, 18, 18), read.entries.map { it.apiVersion })
        assertEquals(PluginArtifact(url("reddit", "1.0.3"), sha256(reddit), reddit.size.toLong()), read.entry("reddit")?.artifact(PluginPlatform.DESKTOP))
        assertNull(misread(read, catalogue))

        val dir = tempDir("published")
        val manager = manager(dir, catalogue)
        runBlocking {
            assertTrue(manager.refresh())
            ids.forEach { manager.install(it) }
            assertEquals(listOf("reddit", "stocks"), manager.installed().map { it.id })
            val failures = ids.associateWith { manager.state.value[it]?.status }
            assertEquals(PluginStatus.Failed(PluginFailure.NeedsNewerApp(19), null), failures["future"])
            assertEquals(null, failures["ancient"], "built for an API older than this app loads: not on offer")
            assertTrue((failures["evil"] as PluginStatus.Failed).reason is PluginFailure.BadSignature)
            assertTrue((failures["plain"] as PluginStatus.Failed).reason is PluginFailure.BadSignature)
            assertTrue((failures["twin"] as PluginStatus.Failed).reason is PluginFailure.BadManifest)
            assertTrue(manager.load("reddit") is PluginLoad.Loaded)
        }
        dir.deleteRecursively()
        assertNull(storeRun(catalogue))
    }

    @Test
    fun theRootPluginsJsonIsReadAsBeforeAndOffersNothingToInstall() {
        // XTA's own catalogue, which installed XTA builds read; this app reads the native-plugins release's.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "plugins.json") }.first { it.isFile && File(it.parentFile, "native").isDirectory }
        val read = assertNotNull(PluginCatalogue.parse(root.readText()), "still a catalogue, so it replaces no kept copy with nothing")
        assertEquals(PluginCatalogue(null, emptyList()), read, "no entry gives a version, so none could be a folder")
        assertEquals(emptyList(), storeListing(read, emptyMap(), PluginPlatform.DESKTOP, api, showPrivate = true))
        assertNull(storeRun(root.readText()))
    }

    @Test
    fun noChangeToTheCatalogueThrowsOrInstallsWhatItShouldNot() {
        val root = J.parse(catalogue).raw!!
        val mutants = JsonMutants.of(root).map { it.toString() to it.apply(root).toString() }
        check("plugins.json", broken(catalogue) + mutants, throughTheStore = JsonMutants.cap(600))
    }

    @Test
    fun anEntryThatCouldReachOutsideItsFolderIsNeverInstalled() {
        val bytes = served.getValue(url("reddit", "1.0.3"))
        val file = """{"url": "${url("reddit", "1.0.3")}", "sha256": "${sha256(bytes)}", "size": ${bytes.size}}"""
        val attempts = listOf("../reddit" to "1.0.3", "reddit/../../x" to "1.0.3", "reddit" to "../1.0.3", "reddit" to "1.0.3/../../..", ".downloads" to "1.0.3", "reddit\u0000" to "1.0.3", "REDDIT" to "1.0.3", "reddit" to "1.0.3\n")
        val body = """{"apiVersion": 18, "plugins": [${attempts.joinToString(",") { (id, version) -> """{"id": ${JsonPrimitive(id)}, "version": ${JsonPrimitive(version)}, "desktop": $file}""" }}]}"""
        assertEquals(emptyList(), PluginCatalogue.parse(body)?.entries)
        assertNull(storeRun(body))
    }

    // ---- what a plugin says of itself ----

    @Test
    fun noChangeToAPluginsOwnManifestGetsItInstalledUnlessItSaysWhatTheCatalogueDoes() {
        val manifest = J.parse(manifestJson("reddit", "1.0.3", 18)).raw!!
        val awkward = listOf("4294967298", "\"4294967298\"", "18.0", "\"18\"", "19", "1", "17").map { "apiVersion $it" to manifestJson("reddit", "1.0.3").replace("\"apiVersion\": 1", "\"apiVersion\": $it") } +
            listOf("an entry class of the app's" to manifestJson("reddit", "1.0.3", 18, entry = "java.lang.Object"), "another id" to manifestJson("twin", "1.0.3", 18))
        val bodies = JsonMutants.of(manifest).map { it.toString() to it.apply(manifest).toString() } + awkward
        val failures = ArrayList<String>()
        bodies.forEach { (change, body) ->
            try {
                val jar = TestKeys.sign(zip(listOf(PluginManifest.NAME to body.toByteArray(), classBytes(HelloPlugin::class.java))), TestKeys.app)
                val files = mapOf(url("reddit", "1.0.3") to jar)
                val entry = """{"id": "reddit", "version": "1.0.3", "apiVersion": 18, "desktop": {"url": "${url("reddit", "1.0.3")}", "sha256": "${sha256(jar)}", "size": ${jar.size}}}"""
                val dir = tempDir("manifest")
                try {
                    val manager = manager(dir, """{"plugins": [$entry]}""", files)
                    val installed = runBlocking { manager.refresh(); manager.install("reddit"); manager.installed() }
                    val said = PluginManifest.parse(body)
                    val raw = J.parse(body).raw
                    val expected = said != null && said.id == "reddit" && said.version == "1.0.3" && api.supports(said.apiVersion) &&
                        written(raw.member("apiVersion"))?.compareTo(BigDecimal(said.apiVersion)) == 0
                    when {
                        installed.isNotEmpty() != expected -> failures += "$change: installed $installed, manifest read as $said"
                        installed.isNotEmpty() && installed.single().let { PluginManifest(it.id, it.version, it.apiVersion, it.entryClass) } != said -> failures += "$change: record ${installed.single()}"
                        installed.isNotEmpty() -> (runBlocking { manager.load("reddit") } as? PluginLoad.Loaded)?.let { (it.classLoader as? Closeable)?.close() }
                    }
                } finally {
                    dir.deleteRecursively()
                }
            } catch (t: Throwable) {
                failures += "$change: threw $t at ${t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative") }}"
            }
        }
        println("xta-plugin.json: ${bodies.size} manifests signed and installed")
        assertTrue(failures.isEmpty(), "${failures.size} manifests failed:\n" + failures.take(25).joinToString("\n"))
    }

    // ---- the record of an install, beside the file on the desktop ----

    @Test
    fun noChangeToAnInstallsRecordGetsAFileLoadedThatItDoesNotDescribe() {
        val dir = tempDir("records")
        try {
            val genuine = runBlocking {
                val manager = manager(dir, catalogue)
                manager.refresh()
                manager.install("reddit")
                manager.installed().single()
            }
            val records = File(dir, "store/plugins/installed.json")
            val root = J.parse(records.readText()).raw!!
            val hostile = listOf(17, 19, 4294967314L).map { "apiVersion $it" to InstalledRecords.encode(listOf(genuine)).replace("\"apiVersion\":18", "\"apiVersion\":$it") } +
                listOf("java.lang.Object", "com.aimdi.xtanative.pluginhost.testplugin.NeedsArgument").map { "entry $it" to InstalledRecords.encode(listOf(genuine.copy(entryClass = it))) }
            val bodies = JsonMutants.of(root).map { it.toString() to it.apply(root).toString() } + hostile
            val failures = ArrayList<String>()
            bodies.forEach { (change, body) ->
                try {
                    records.writeText(body)
                    val manager = manager(dir, catalogue)
                    runBlocking {
                        val record = manager.installed().firstOrNull()
                        val load = manager.load("reddit")
                        if (load is PluginLoad.Loaded) {
                            (load.classLoader as? Closeable)?.close()
                            // What the store shows of it may change; what is loaded, from where, for which API, may not.
                            val loaded = record?.copy(installedAt = genuine.installedAt, category = genuine.category, name = genuine.name, description = genuine.description)
                            if (loaded != genuine) failures += "$change: loaded from the record $record"
                        }
                    }
                } catch (t: Throwable) {
                    failures += "$change: threw $t at ${t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative") }}"
                }
            }
            println("installed.json: ${bodies.size} records loaded from")
            assertTrue(failures.isEmpty(), "${failures.size} records failed:\n" + failures.take(25).joinToString("\n"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
