package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.core.x.XRateLimits

/** Which slice of X accounts Settings › Accounts shows. */
internal enum class AccountFilter { ALL, ATTENTION, IN_FEEDS, HIDDEN }

/** Pool-wide health overview shown at the top of Settings › Accounts. */
internal data class AccountHealthSummary(
    val total: Int,
    val healthy: Int,
    val attention: Int,
    val rateLimited: Int,
    val hidden: Int,
)

/** One X account alongside its current feed visibility, health, and active endpoint rate limits. */
internal data class AccountItem(
    val account: XAccount,
    val inFeeds: Boolean,
    val health: XAccountHealth,
    val activeLimits: Map<String, Long>,
    val needsAttention: Boolean,
    val looksSignedOut: Boolean,
) {
    /** Earliest active rate-limit reset time across endpoints, or null if none are limited. */
    val nextLimitResetAt: Long? get() = activeLimits.values.minOrNull()
}

/** Pure inspection, filtering, and batch retry rules for Settings › Accounts. */
internal object AccountHub {
    /** Whether [health] currently blocks or requires probing an account at [now]. */
    fun needsAttention(health: XAccountHealth, now: Long): Boolean = health.resting(now) || health.needsProbe(now)

    /** Earliest future timestamp when any active rate limit or health cooldown expires, or null if none are running. */
    fun nextExpiryAt(items: List<AccountItem>, now: Long): Long? = items.asSequence()
        .flatMap { item ->
            sequenceOf(
                item.nextLimitResetAt,
                item.health.pausedUntil,
                item.health.lockedAt?.let { it + XAccountPolicy.LOCKED_COOLDOWN_MILLIS },
                item.health.notFoundAt?.let { it + XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS },
            )
        }
        .filterNotNull()
        .filter { it > now }
        .minOrNull()

    fun inspect(
        accounts: List<XAccount>,
        disabledIds: List<String>,
        healthStore: XAccountHealthStore,
        limits: XRateLimits,
        now: Long,
    ): Pair<AccountHealthSummary, List<AccountItem>> {
        val items = accounts.map { account ->
            val health = healthStore.read(account.id)
            val activeLimits = limits.activeFor(account.id, now)
            val signedOut = health.flagged(now) || (health.notFoundAt != null && health.consecutiveNotFound >= XAccountPolicy.NOT_FOUND_THRESHOLD)
            val attention = needsAttention(health, now)
            AccountItem(
                account = account,
                inFeeds = ForYouAccounts.isOn(account.id, disabledIds),
                health = health,
                activeLimits = activeLimits,
                needsAttention = attention,
                looksSignedOut = signedOut,
            )
        }
        val attentionCount = items.count { it.needsAttention }
        val summary = AccountHealthSummary(
            total = items.size,
            healthy = items.size - attentionCount,
            attention = attentionCount,
            rateLimited = items.count { it.activeLimits.isNotEmpty() },
            hidden = items.count { !it.inFeeds },
        )
        return summary to items
    }

    fun filter(items: List<AccountItem>, filter: AccountFilter, query: String): List<AccountItem> {
        val needle = query.trim().removePrefix("@").lowercase()
        return items.filter { item ->
            val matchesFilter = when (filter) {
                AccountFilter.ALL -> true
                AccountFilter.ATTENTION -> item.needsAttention
                AccountFilter.IN_FEEDS -> item.inFeeds
                AccountFilter.HIDDEN -> !item.inFeeds
            }
            val matchesQuery = needle.isEmpty() || item.account.screenName.orEmpty().lowercase().contains(needle)
            matchesFilter && matchesQuery
        }
    }

    /** Clears health flags on every account needing attention and returns how many were reset. */
    fun retryAll(items: List<AccountItem>, healthStore: XAccountHealthStore): Int {
        val resting = items.filter { it.needsAttention }
        resting.forEach { healthStore.write(it.account.id, XAccountHealth()) }
        return resting.size
    }
}
