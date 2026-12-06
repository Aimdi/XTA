package com.aimdi.xtanative.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import com.aimdi.xtanative.ui.trends.DiscoverBody
import com.aimdi.xtanative.ui.trends.PluginPanes
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModelOwnersTest {
    private class Held : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    private fun ViewModelStoreOwner.held(): Held = ViewModelProvider.create(
        this,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T = Held() as T
        },
    )[Held::class]

    @Test
    fun aPartKeepsItsViewModelsUntilMoreThanTheKeptOthersWereAskedFor() {
        val owners = ModelOwners(max = 2)
        val first = owners.of("a").held()
        assertSame(first, owners.of("a").held())
        owners.of("b").held()
        owners.of("a")
        val second = owners.of("b").held()
        owners.of("c").held()
        assertEquals(listOf("b", "c"), owners.keys)
        assertTrue(first.cleared)
        assertFalse(second.cleared)
        assertNotSame(first, owners.of("a").held())
    }

    @Test
    fun partsLeftOutOrAllAtTheEndAreLetGo() {
        val owners = ModelOwners()
        val kept = owners.of("search:cats").held()
        val gone = owners.of("profile:dogs").held()
        owners.retain(listOf("search:cats", "group:1"))
        assertEquals(listOf("search:cats"), owners.keys)
        assertTrue(gone.cleared)
        assertFalse(kept.cleared)
        val screen = KeptModelOwners()
        val inside = screen.owners.of("x").held()
        ViewModelStoreOwnerOf(screen).viewModelStore.clear()
        assertTrue(inside.cleared)
        assertTrue(screen.owners.keys.isEmpty())
    }

    @Test
    fun discoverKeepsEachSearchApartAndOneLandingPerPlugin() {
        assertNotEquals(PluginPanes.keyOf("hn", DiscoverBody.PLUGIN_SEARCH, "a"), PluginPanes.keyOf("hn", DiscoverBody.PLUGIN_SEARCH, "b"))
        assertNotEquals(PluginPanes.keyOf("hn", DiscoverBody.PLUGIN_SEARCH, "a"), PluginPanes.keyOf("tiktok", DiscoverBody.PLUGIN_SEARCH, "a"))
        assertEquals(PluginPanes.keyOf("hn", DiscoverBody.PLUGIN_LANDING, ""), PluginPanes.keyOf("hn", DiscoverBody.PLUGIN_LANDING, "typed"))
    }

    /** A store holding [model] alone, so clearing it clears [model] as its screen's going would. */
    private class ViewModelStoreOwnerOf(model: ViewModel) : ViewModelStoreOwner {
        override val viewModelStore = androidx.lifecycle.ViewModelStore()

        init {
            ViewModelProvider.create(
                this,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T = model as T
                },
            )[model::class]
        }
    }
}
