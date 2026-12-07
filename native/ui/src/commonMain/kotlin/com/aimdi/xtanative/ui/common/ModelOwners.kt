package com.aimdi.xtanative.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/** The view models of one part of a screen, cleared on their own when that part is gone for good. */
internal class ModelOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/**
 * The parts of a long-lived screen that each keep view models of their own
 * (a deck's column, the search a pane shows), by key: a part gone for good
 * lets its view models go, and their work stop, while the screen stays. A
 * part is gone once [retain] leaves it out, once more than [max] others were
 * asked for since it was ([of]), or at [clear], when the screen is.
 */
internal class ModelOwners(private val max: Int = Int.MAX_VALUE) {
    private val owners = LinkedHashMap<String, ModelOwner>(16, 0.75f, true)

    /** The owner of [key]'s view models, made when it has none; the [max] asked for last are kept. */
    @Synchronized
    fun of(key: String): ViewModelStoreOwner {
        val owner = owners.getOrPut(key, ::ModelOwner)
        while (owners.size > max) drop(owners.keys.first())
        return owner
    }

    /** Lets go of every part but [keys]. */
    @Synchronized
    fun retain(keys: Collection<String>) {
        owners.keys.filter { it !in keys }.forEach(::drop)
    }

    /** Lets go of every part. */
    @Synchronized
    fun clear() {
        owners.keys.toList().forEach(::drop)
    }

    /** The parts kept, from the one asked for longest ago (tests). */
    val keys: List<String> @Synchronized get() = owners.keys.toList()

    private fun drop(key: String) {
        owners.remove(key)?.viewModelStore?.clear()
    }
}

/** [ModelOwners] as a view model of the screen they are parts of, so they go when it does. */
internal class KeptModelOwners(max: Int = Int.MAX_VALUE) : ViewModel() {
    val owners = ModelOwners(max)

    override fun onCleared() = owners.clear()
}
