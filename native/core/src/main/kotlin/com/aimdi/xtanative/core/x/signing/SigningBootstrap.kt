package com.aimdi.xtanative.core.x.signing

import com.aimdi.xtanative.core.x.XTransport
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * X's pages had no signing data, or the signer could not be found or read.
 * Not an IOException: it is no network blip, and is not retried at once.
 */
class SigningUnavailableException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** A derived [TransactionSigner] and whether it came from an anonymous page (reusable across all accounts). */
data class DerivedSigner(val signer: TransactionSigner, val anonymous: Boolean)

/**
 * Derives a [TransactionSigner] from what x.com serves, as XTA's
 * ClientTransaction.initialize does (docs/fix-x-signing.md): a page with the
 * key and the loading animations, then the signing script it names.
 */
class SigningBootstrap(private val http: XHttp) {
    suspend fun derive(cookie: String?): TransactionSigner = deriveWithScope(cookie).signer

    /** Derives a signer and reports whether it came from a cookieless page (`/i/jf/` or login) that every session can share. */
    suspend fun deriveWithScope(cookie: String?): DerivedSigner {
        val assets = SigningAssets(http)
        val (page, signer, anonymous) = bootstrapPage(assets, cookie)
        return DerivedSigner(TransactionSigner.derive(page, signer.source ?: assets.read(signer.url)), anonymous)
    }

    private suspend fun bootstrapPage(assets: SigningAssets, cookie: String?): Triple<Document, SigningScript, Boolean> {
        // Since late September 2026 the logged-out pages are X's new web app,
        // whose bundles carry no names; /i/jf/ still serves the older one, with
        // its signer in the chunk map, signed in or not. Since October X answers
        // some addresses' /home and /search with a browser check the sign-in
        // page is spared. /i/jf/ and the sign-in page get no session.
        val pages = listOf(
            JF to null,
            HOME to cookie,
            SEARCH to cookie,
            LOGIN to null,
        )
        // What each page lacked, so a failure says which part of x.com changed.
        val lacked = ArrayList<String>()
        for ((url, pageCookie) in pages) {
            val response = fetchPage(url, pageCookie)
            if (url != LOGIN && response.code in setOf(403, 404)) {
                lacked += "${url.encodedPath}: HTTP ${response.code}"
                continue
            }
            if (!response.isSuccessful) throw SigningUnavailableException("X transaction bootstrap returned HTTP ${response.code}")
            val document = Jsoup.parse(response.body, url.toString())
            val missing = TransactionSigner.missingBootstrapData(document)
            if (missing != null) {
                lacked += "${url.encodedPath}: $missing (${response.body.length} characters, \"${document.title().take(60)}\")"
                continue
            }
            val signer = ondemandUrlOf(response.body, document)?.let(::SigningScript) ?: assets.discover(document)
            if (signer != null) return Triple(document, signer, pageCookie == null)
            lacked += "${url.encodedPath}: no signing script"
        }
        throw SigningUnavailableException("X pages did not contain transaction signing data: ${lacked.joinToString("; ")}")
    }

    private suspend fun fetchPage(start: HttpUrl, cookie: String?): XResponse {
        var url = start
        repeat(MAX_REDIRECTS + 1) { redirects ->
            val headers = if (cookie.isNullOrEmpty()) BOOTSTRAP_HEADERS else BOOTSTRAP_HEADERS + ("Cookie" to cookie)
            val response = http.get(url, headers, followRedirects = false)
            if (response.code !in REDIRECTS) return response
            val next = response.header("location")?.let { url.resolve(it) }
            if (redirects >= MAX_REDIRECTS || next == null || !isX(next)) {
                throw SigningUnavailableException("X transaction bootstrap redirect was refused")
            }
            url = next
        }
        throw SigningUnavailableException("X transaction bootstrap redirect was refused")
    }

    companion object {
        private val JF = "https://x.com/i/jf/".toHttpUrlOrNull()!!
        private val HOME = "https://x.com/home".toHttpUrlOrNull()!!
        private val SEARCH = "https://x.com/search?q=AI&f=live".toHttpUrlOrNull()!!
        private val LOGIN = "https://x.com/i/flow/login".toHttpUrlOrNull()!!
        private const val MAX_REDIRECTS = 3
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
        private const val ONDEMAND_TEMPLATE = "https://abs.twimg.com/responsive-web/client-web/ondemand.s.%sa.js"

        private val BOOTSTRAP_HEADERS = mapOf(
            "Accept-Language" to "en-US,en;q=0.9",
            "Cache-Control" to "no-cache",
            "Referer" to "https://x.com",
            "User-Agent" to XTransport.USER_AGENT,
            "X-Twitter-Active-User" to "yes",
            "X-Twitter-Client-Language" to "en",
        )

        private val ondemandIndex = Regex("""(?:^|[,{])\s*["']?(\d+)["']?\s*:\s*["']ondemand\.s["']""", RegexOption.MULTILINE)
        private val signingBundlePath = Regex("""^/responsive-web/client-web/ondemand\.s\.[a-zA-Z0-9_-]+\.js$""")

        private fun isX(url: HttpUrl) =
            url.scheme == "https" && url.host == "x.com" && url.port == 443 && url.username.isEmpty() && url.password.isEmpty()

        /** The signing bundle the page names, by script tag or through the runtime's chunk map. */
        internal fun ondemandUrlOf(html: String, page: Document): HttpUrl? {
            for (script in page.select("script[src]")) {
                val url = script.attr("src").toHttpUrlOrNull()
                if (url != null && isSigningBundle(url)) return url
            }
            return chunkMapSigner(html)
        }

        /**
         * The signing bundle a webpack runtime names in [source]: the chunk
         * whose name is `ondemand.s`, by the hash the runtime keeps for it. The
         * home page carries the runtime inline; the sign-in page loads it as a
         * script, so the asset search asks every script it reads.
         */
        internal fun chunkMapSigner(source: String): HttpUrl? {
            val index = ondemandIndex.find(source)?.groupValues?.get(1) ?: return null
            val hash = Regex("""(?:^|[,{])\s*["']?${Regex.escape(index)}["']?\s*:\s*["']([a-zA-Z0-9_-]+)["']""")
                .findAll(source).map { it.groupValues[1] }.firstOrNull { it != "ondemand.s" && !it.contains('.') } ?: return null
            val url = ONDEMAND_TEMPLATE.format(hash).toHttpUrlOrNull() ?: return null
            return url.takeIf { isSigningBundle(it) }
        }

        private fun isSigningBundle(url: HttpUrl) =
            url.scheme == "https" && url.host == "abs.twimg.com" && url.port == 443 && url.username.isEmpty() &&
                url.query == null && url.fragment == null && signingBundlePath.matches(url.encodedPath)
    }
}

/** The signing script at [url], with its [source] when the search has read it already. */
internal class SigningScript(val url: HttpUrl, val source: String? = null)

/**
 * Finds the current signing script without evaluating any JavaScript, as XTA's
 * SigningAssets does: the scripts a page links, then their module imports,
 * importers first, at most [MAX_ASSETS] downloads, [CONCURRENCY] at a time.
 *
 * X's new web app names its bundles by hash alone, so there a signer is known
 * by what it holds: the `(a[N], 16)` calls its indices come from. It sits
 * behind the bundle that sends the `x-client-transaction-id` header, so the
 * imports of such a bundle are read first, of the one importing least first.
 */
internal class SigningAssets(private val http: XHttp) {
    private val visited = HashSet<HttpUrl>()
    /** Counted atomically: a wave's reads run side by side, and a lost count would let the search past its cap. */
    private val requests = AtomicInteger()

    suspend fun read(url: HttpUrl): String {
        if (!trusted(url) || !claimRequest()) throw SigningUnavailableException("X transaction signing asset limit exceeded")
        val response = http.get(url, emptyMap(), followRedirects = false)
        if (!response.isSuccessful) throw SigningUnavailableException("X signing bundle returned HTTP ${response.code}")
        return response.body
    }

    /** Takes one of the [MAX_ASSETS] downloads; false once they are spent. */
    private fun claimRequest(): Boolean {
        while (true) {
            val used = requests.get()
            if (used >= MAX_ASSETS) return false
            if (requests.compareAndSet(used, used + 1)) return true
        }
    }

    suspend fun discover(page: Document): SigningScript? {
        val linked = LinkedHashSet<HttpUrl>()
        for (element in page.select("script[src]") + page.select("link[rel=modulepreload][href]")) {
            val url = (element.attr("src").ifEmpty { element.attr("href") }).toHttpUrlOrNull()
            if (url != null && trusted(url)) linked.add(url)
        }
        for (script in page.select("script:not([src])")) linked.addAll(references(PAGE, script.data(), literal))
        linked.firstOrNull { signer(it) }?.let { return SigningScript(it) }
        return search(linked)
    }

    private class Read(val url: HttpUrl, val depth: Int, val source: String) {
        val imports by lazy { references(url, source, moduleImport).toList() }
        val sendsTheHeader get() = TRANSACTION_HEADER in source
    }

    private suspend fun search(roots: Collection<HttpUrl>): SigningScript? = coroutineScope {
        val queue = ArrayDeque<Pair<HttpUrl, Int>>()
        fun enqueue(urls: Collection<HttpUrl>, depth: Int) {
            if (depth > MAX_IMPORT_DEPTH) return
            val fresh = urls.filter { it !in visited }.distinct()
            val next = (fresh.filter(::importer) + fresh.filterNot(::importer)).take(MAX_ASSETS).filter { visited.add(it) }
            next.asReversed().forEach { queue.addFirst(it to depth) }
        }
        enqueue(roots, 0)
        var loaded = 0
        var firstError: Throwable? = null
        while (queue.isNotEmpty() && requests.get() < MAX_ASSETS - 1) {
            // While an importer loads, the bundles around it wait: it usually
            // names the signer, and they are the bulk of what the search reads.
            val importers = importer(queue.first().first)
            val wave = ArrayList<Pair<HttpUrl, Int>>()
            while (wave.size < CONCURRENCY && queue.isNotEmpty() && requests.get() + wave.size < MAX_ASSETS - 1 &&
                importer(queue.first().first) == importers
            ) {
                wave.add(queue.removeFirst())
            }
            val sources = wave.map { (url, _) -> async { runCatching { read(url) } } }.awaitAll()
            val reads = ArrayList<Read>()
            for ((index, result) in sources.withIndex()) {
                val (url, depth) = wave[index]
                val source = result.getOrNull()
                if (source == null) {
                    firstError = firstError ?: result.exceptionOrNull()
                    continue
                }
                loaded++
                references(url, source, literal).firstOrNull { signer(it) }?.let { return@coroutineScope SigningScript(it) }
                SigningBootstrap.chunkMapSigner(source)?.let { return@coroutineScope SigningScript(it) }
                if (holdsSigner(source)) return@coroutineScope SigningScript(url, source)
                reads.add(Read(url, depth, source))
            }
            // Each enqueue goes to the front: the imports wanted first go last.
            reads.sortedWith(compareBy<Read>({ it.sendsTheHeader }, { -it.imports.size }))
                .forEach { enqueue(it.imports, it.depth + 1) }
        }
        if (loaded == 0) firstError?.let { throw it }
        null
    }

    companion object {
        const val MAX_ASSETS = 16
        const val CONCURRENCY = 4
        const val MAX_IMPORT_DEPTH = 3
        private const val TRANSACTION_HEADER = "x-client-transaction-id"

        /** The row index and at least one key-byte index: what a signer, named or not, holds. */
        private const val SIGNER_CALLS = 2
        private val PAGE = "https://x.com/".toHttpUrlOrNull()!!

        private val trustedPath = Regex("""^/(?:x-web|responsive-web/client-web)/[a-zA-Z0-9_./~-]+\.js$""")
        private val signerName = Regex("""^(?:sign\.o|ondemand\.s)[.-][a-zA-Z0-9_-]+\.js$""")
        private val importerName = Regex("""^(?:startup-dynamic|client-transaction-id-plugin)[.-]""")

        // Template literals count only when constant: ${...} is never evaluated.
        private val literal = Regex("""(["'`])([^"'`\s$]+\.js)\1""")
        private val moduleImport = Regex("""(?:\bfrom\s*|\bimport\s*\(?\s*)(["'`])([^"'`\s$]+\.js)\1""")

        fun trusted(url: HttpUrl) =
            url.scheme == "https" && url.host == "abs.twimg.com" && url.port == 443 && url.username.isEmpty() &&
                url.query == null && url.fragment == null && url.pathSegments.none { it == "." || it == ".." } &&
                trustedPath.matches(url.encodedPath)

        fun signer(url: HttpUrl) = trusted(url) && signerName.matches(url.pathSegments.last())

        fun importer(url: HttpUrl) = importerName.containsMatchIn(url.pathSegments.last())

        fun holdsSigner(source: String) = TransactionSigner.indexCallsIn(source) >= SIGNER_CALLS

        fun references(parent: HttpUrl, source: String, pattern: Regex): Sequence<HttpUrl> =
            pattern.findAll(source).mapNotNull { parent.resolve(it.groupValues[2]) }.filter(::trusted)
    }
}
