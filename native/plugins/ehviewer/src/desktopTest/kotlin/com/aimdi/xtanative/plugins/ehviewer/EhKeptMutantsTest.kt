package com.aimdi.xtanative.plugins.ehviewer

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.ehviewer.EhCategory
import com.aimdi.xtanative.networks.ehviewer.EhGallery
import com.aimdi.xtanative.store.StoreFile
import com.aimdi.xtanative.store.settings.EhViewerPrefs
import com.aimdi.xtanative.store.settings.Settings
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (the favourites, the reading
 * history, the account's cookies and the front page's categories) reshaped
 * one field at a time ([JsonMutants]): a file damaged, written by another
 * version or restored from a backup reads as what is left or as nothing
 * kept, never a throw. Every fixture is what the plugin's own writer keeps.
 */
class EhKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-01T10:00:00Z")
    private val folder: File = Files.createTempDirectory("eh-kept-mutants").toFile()

    private fun file(name: String) = StoreFile(File(folder, name))

    private val gallery = EhGallery(
        gid = 618395, token = "0439fa3666", title = "A gallery", titleJpn = "ギャラリー", category = EhCategory.DOUJINSHI,
        thumbUrl = "https://ehgt.org/t/00/00/thumb.jpg", uploader = "someone", postedAt = at.minusSeconds(86_400), pageCount = 24, rating = 4.5,
    )
    private val plain = EhGallery(gid = 618396, token = "abcdef0123", title = "Another")

    @Test
    fun theFavouritesReshapedNeverCrash() {
        val file = file("favorites.json")
        val kept = runBlocking {
            EhFavorites(file) { at }.apply { toggle(gallery) }
            EhFavorites(file) { at.plusSeconds(60) }.apply { toggle(plain) }.export()
        }
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                file.write(text)
                EhFavorites(file) { at }.apply { load().map { EhRows.gallery(it.gallery) } }.toggle(gallery)
                EhFavorites(file) { at }.import(text)
            }
        }
    }

    @Test
    fun theReadingHistoryReshapedNeverCrashes() {
        val file = file("history.json")
        val kept = runBlocking {
            EhHistory(file) { at }.apply { remember(gallery, 7) }
            EhHistory(file) { at.plusSeconds(60) }.apply { remember(plain, 1) }.export()
        }
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                file.write(text)
                EhHistory(file) { at }.apply { load().map { EhRows.gallery(it.gallery) } }.apply { lastPage(gallery.gid) }.remember(gallery, 8)
                EhHistory(file) { at }.import(text)
            }
        }
    }

    @Test
    fun theCookiesAndTheCategoriesReshapedNeverCrash() {
        JsonMutants.assertReads(EhCookies.encode("ipb_member_id=1; ipb_pass_hash=abc; igneous=def"), never) { EhCookies.decode(it) }
        val chosen = EhConfig.categoriesText(setOf(EhCategory.DOUJINSHI, EhCategory.ARTIST_CG, EhCategory.NON_H))
        JsonMutants.assertReads(chosen, never) { text ->
            val kept = Settings().with(EhViewerPrefs.categories, text)
            EhConfig.withCategory(EhConfig.withCategory(kept, EhCategory.MANGA, chosen = true), EhCategory.DOUJINSHI, chosen = false)
        }
    }
}
