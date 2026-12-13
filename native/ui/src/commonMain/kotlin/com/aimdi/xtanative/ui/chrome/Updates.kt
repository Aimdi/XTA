package com.aimdi.xtanative.ui.chrome

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** What updates an install: the APK on Android, the tarball or the Arch package on the desktop, as each release and prerelease carries them. */
enum class UpdateFile {
    APK,
    TARBALL,
    PACKAGE,
    ;

    /** Whether the file named [name] is this one. */
    fun names(name: String): Boolean = when (this) {
        APK -> name.startsWith("xta-native-") && name.endsWith(".apk")
        TARBALL -> name.startsWith("xta-native-desktop-") && name.endsWith("-linux-x64.tar.gz")
        PACKAGE -> name.startsWith("xta-native-") && name.endsWith(".pkg.tar.zst")
    }
}

/**
 * A release of XTA Native, `v1.0.0`, or a prerelease, `native-0.1.45`: its
 * [version], its page on GitHub, its files' addresses by name, and whether
 * GitHub marks it a [prerelease].
 */
data class NativeRelease(
    val tag: String,
    val version: List<Int>,
    val page: String,
    val files: Map<String, String>,
    val prerelease: Boolean = true,
    val apk: ApkAsset? = null,
) {
    /** The address of the file that updates an install of [file], or null when this release has none. */
    fun fileFor(file: UpdateFile): String? = files.entries.firstOrNull { file.names(it.key) }?.value

    /** The name of the file that updates an install of [file] (`xta-native-1.0.15-1-x86_64.pkg.tar.zst`), or null when this release has none. */
    fun fileNameFor(file: UpdateFile): String? = files.keys.firstOrNull { file.names(it) }
}

/**
 * XTA's update check (lib/utils/updates.dart) for XTA Native, whose
 * releases are this repository's `v*` releases and whose test builds are its
 * `native-*` prereleases: the newest of them that carries this install's
 * file is offered when it is newer than this build. An install of a release
 * is offered releases only; a prerelease or a local build, either.
 */
object NativeUpdates {
    const val REPOSITORY = "Aimdi/XTA"

    /** GitHub's newest releases, XTA's own among them. */
    val RELEASES: HttpUrl = "https://api.github.com/repos/$REPOSITORY/releases?per_page=100".toHttpUrl()

    /** Where the Arch package puts the app; the tarball goes wherever the reader unpacks it. */
    private const val PACKAGE_HOME = "/opt/xta-native/"

    private val TAG = Regex("""^(?:native-|v)(\d+(?:\.\d+)*)$""")

    /** A release's tag: `v1.0.0`. */
    private val RELEASE_TAG = Regex("""^v\d+(?:\.\d+)*$""")

    /** `native-0.1.45` as [0, 1, 45], `v1.0.0` as [1, 0, 0]; null for any other tag (`native-plugins`, XTA's `aimdi186`, `v4.12.0-aimdi44`, a number past an Int). */
    fun versionOf(tag: String): List<Int>? = TAG.find(tag.trim())?.groupValues?.get(1)?.split('.')?.map { it.toIntOrNull() ?: return null }

    /** A version name, `0.1.45`, as numbers; null for one that is not. */
    fun numbersOf(version: String): List<Int>? = version.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.isNotEmpty() }

    /** XTA Native's releases and prereleases GitHub lists in [json], drafts left out. */
    fun releases(json: String): List<NativeRelease> = J.parse(json).list.mapNotNull { release ->
        val tag = release["tag_name"].string ?: return@mapNotNull null
        val version = versionOf(tag) ?: return@mapNotNull null
        if (release["draft"].boolean == true) return@mapNotNull null
        val assets = release["assets"].list
        val files = assets.mapNotNull { asset ->
            val name = asset["name"].string ?: return@mapNotNull null
            asset["browser_download_url"].string?.let { name to it }
        }.toMap()
        val page = release["html_url"].string ?: "https://github.com/$REPOSITORY/releases/tag/$tag"
        val apk = assets.singleOrNull { it["name"].string == "xta-native-${version.joinToString(".")}.apk" }
            ?.let { ApkAsset.from(tag, version.joinToString("."), it) }
        NativeRelease(tag, version, page, files, prerelease = release["prerelease"].boolean != false, apk = apk)
    }

    /** Whether [installedTag] is a release's own tag (`v1.0.0`), not a prerelease's or a local build's. */
    fun isReleaseTag(installedTag: String): Boolean = RELEASE_TAG.matches(installedTag.trim())

    /** What an install of [installedTag] may be offered: only releases for a release, everything else otherwise. */
    fun offerable(releases: List<NativeRelease>, installedTag: String): List<NativeRelease> =
        if (isReleaseTag(installedTag)) releases.filterNot { it.prerelease } else releases

    /** The newest of [releases] that carries [file]. */
    fun newest(releases: List<NativeRelease>, file: UpdateFile): NativeRelease? =
        releases.filter { it.fileFor(file) != null }.maxWithOrNull { a, b -> compare(a.version, b.version) }

    /**
     * Whether [latest] is newer than this build. [installedTag] is its own
     * release (`v1.0.0`) or prerelease (`native-0.1.45`) and wins; a local build has none, and only
     * knows the version its build file names, whose last number is the run
     * that would have built it: as XTA ignores fork builds of its own
     * version, only the numbers before it are compared then.
     */
    fun isNewer(latest: NativeRelease, installedTag: String, installedVersion: String): Boolean {
        versionOf(installedTag)?.let { return compare(latest.version, it) > 0 }
        val installed = numbersOf(installedVersion) ?: return false
        return compare(latest.version.dropLast(1), installed.dropLast(1)) > 0
    }

    /** Where pacman keeps one folder per installed package, `<name>-<version>-<release>`. */
    const val PACMAN_LOCAL = "/var/lib/pacman/local"

    /** pacman's folder for the installed xta-native package (`xta-native-1.0.14-1`), not another whose name only starts so. */
    private val PACKAGE_ENTRY = Regex("""^xta-native-\d[^-]*-[^-]+$""")

    /** A file name a command can carry unquoted. */
    private val SAFE_NAME = Regex("""^[A-Za-z0-9][A-Za-z0-9._+-]*$""")

    /**
     * What updates a desktop install whose Java runtime is at [javaHome]:
     * the Arch package where the app runs from the package's own place and
     * pacman has it installed ([pacmanLocal], the names in [PACMAN_LOCAL]),
     * else the tarball. Reading a folder's names is cheap; `pacman -Qo` is not.
     */
    fun desktopFile(javaHome: String, pacmanLocal: List<String>): UpdateFile =
        if (javaHome.startsWith(PACKAGE_HOME) && pacmanLocal.any { PACKAGE_ENTRY.matches(it) }) UpdateFile.PACKAGE else UpdateFile.TARBALL

    /**
     * The command that installs [fileName], run in the folder it was saved
     * to: pacman for the package; for the tarball, unpacking it and its own
     * install.sh, which puts it in the menu. Null for the APK, which Android
     * installs itself, and for a name no shell should be handed.
     */
    fun installCommand(file: UpdateFile, fileName: String): String? {
        if (!SAFE_NAME.matches(fileName) || !file.names(fileName)) return null
        return when (file) {
            UpdateFile.APK -> null
            UpdateFile.PACKAGE -> "sudo pacman -U ./$fileName"
            UpdateFile.TARBALL -> "tar -xzf $fileName && ./${fileName.removeSuffix(".tar.gz")}/install.sh"
        }
    }

    /** Whether [release] is still offered, the reader having skipped [skippedTag] ("Skip this version"): a newer one is. */
    fun offered(release: NativeRelease, skippedTag: String): Boolean = release.tag != skippedTag.trim()

    /**
     * Reads the releases and says which one to offer this install of [file]
     * ([installedTag], [installedVersion] as [isNewer] takes them): null when
     * none is newer, or when GitHub does not answer.
     */
    suspend fun check(http: XHttp, file: UpdateFile, installedTag: String, installedVersion: String): NativeRelease? =
        latest(http, file, installedTag)?.takeIf { isNewer(it, installedTag, installedVersion) }

    /** A manual check must distinguish a current installation from a failed lookup. */
    suspend fun latest(http: XHttp, file: UpdateFile, installedTag: String): NativeRelease? {
        val response = try {
            http.get(RELEASES, mapOf("Accept" to "application/vnd.github+json"), followRedirects = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return null
        }
        if (response.code != 200) return null
        return withContext(Dispatchers.Default) { newest(offerable(releases(response.body), installedTag), file) }
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }
}
