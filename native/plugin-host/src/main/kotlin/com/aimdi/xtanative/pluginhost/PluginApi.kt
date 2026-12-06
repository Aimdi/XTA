package com.aimdi.xtanative.pluginhost

/**
 * The plugin API versions this app loads: the `:plugin-api` it was built
 * with, and any older one it still keeps working. A plugin built for another
 * is offered as "needs a newer XTA Native" (or waits for its own update), never
 * loaded.
 */
class PluginApi(val versions: Set<Int>) {
    constructor(vararg versions: Int) : this(versions.toSet())

    init {
        require(versions.isNotEmpty()) { "an app loads at least one plugin API version" }
    }

    fun supports(apiVersion: Int): Boolean = apiVersion in versions

    /** Why a plugin built for [apiVersion] cannot load here, or null when it can. */
    fun refusal(apiVersion: Int): PluginFailure? = when {
        supports(apiVersion) -> null
        apiVersion > versions.max() -> PluginFailure.NeedsNewerApp(apiVersion)
        else -> PluginFailure.NeedsNewerPlugin(apiVersion)
    }
}

/** Plugin versions in order: "1.0.10" after "1.0.9", "1.0" the same as "1.0.0", "1.1-beta" before "1.1". */
internal object PluginVersions {
    fun compare(a: String, b: String): Int {
        val left = a.split('.')
        val right = b.split('.')
        return (0 until maxOf(left.size, right.size))
            .map { comparePart(left.getOrElse(it) { "0" }, right.getOrElse(it) { "0" }) }
            .firstOrNull { it != 0 } ?: 0
    }

    private fun comparePart(a: String, b: String): Int {
        val byNumber = compareNumbers(a.takeWhile(::isDigit), b.takeWhile(::isDigit))
        val restA = a.dropWhile(::isDigit)
        val restB = b.dropWhile(::isDigit)
        return when {
            byNumber != 0 -> byNumber
            restA == restB -> 0
            // A release comes after its pre-releases: "1" after "1-beta".
            restA.isEmpty() -> 1
            restB.isEmpty() -> -1
            else -> restA.compareTo(restB)
        }
    }

    /**
     * Two runs of digits by the numbers they write, however long ("10000000000000000000"
     * after "9", where a Long would overflow and make a downgrade look like an update);
     * no digits at all come before any number.
     */
    private fun compareNumbers(a: String, b: String): Int {
        val x = a.trimStart('0')
        val y = b.trimStart('0')
        return when {
            a.isEmpty() || b.isEmpty() -> compareValues(a.isNotEmpty(), b.isNotEmpty())
            x.length != y.length -> compareValues(x.length, y.length)
            else -> x.compareTo(y)
        }
    }

    private fun isDigit(c: Char): Boolean = c in '0'..'9'
}
