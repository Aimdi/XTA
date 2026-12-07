package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.x.http.XResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Session reads and the RSSHub feed answered with 200 and no answer in it:
 * Meta's `{"status": "fail"}` that is no warning, GraphQL's `errors` without
 * `data`, a people search without its `users`, an instance's error object
 * where a JSON Feed was. Each is a failure, not an empty list; an empty list
 * in its own place is still one.
 */
class ThreadsUnusableAnswersTest {
    private val time = FakeTime()
    private val cookies = ThreadsSession(COOKIES)

    private fun failure(block: suspend () -> Unit): ThreadsException = assertFailsWith { runBlocking { block() } }

    @Test
    fun metasFailureBodyWith200IsUnreachableNotNoOne() {
        val meta = FakeMeta { ok(fixture("session_fail.json")) }
        val search = failure { direct(meta, cookies, time = time).searchUsers("maya") }
        assertEquals(ThreadsFailure.UNREACHABLE, search.failure)
        assertEquals(200, search.code)
        assertEquals(ThreadsRetry.MANUAL, search.retry, "a session read waits for the reader")
        val followers = failure { direct(FakeMeta { ok(fixture("session_fail.json")) }, cookies, time = time).people(ThreadsPeopleList.FOLLOWERS, "63404918397") }
        assertEquals(ThreadsFailure.UNREACHABLE, followers.failure)
    }

    @Test
    fun aPeopleSearchWithoutItsUsersIsUnreachableButNoneFoundIsEmpty() = runBlocking {
        val reshaped = failure { direct(FakeMeta { ok("""{"data":{"users":[]},"status":"ok"}""") }, cookies, time = time).searchUsers("maya") }
        assertEquals(ThreadsFailure.UNREACHABLE, reshaped.failure)
        assertTrue(direct(FakeMeta { ok("""{"users":[],"status":"ok"}""") }, cookies, time = time).searchUsers("zzzz").items.isEmpty())
    }

    @Test
    fun aGraphQlAnswerOfErrorsAloneIsARefusalNotNoSuggestions() {
        val meta = FakeMeta { ok(fixture("graphql_errors.json")) }
        val refused = failure { direct(meta, cookies, time = time).suggestedPeople(ThreadsSuggestedRoutes(path = false, query = true)) }
        assertEquals(ThreadsFailure.UNREACHABLE, refused.failure)
        assertEquals("POST", meta.asked.single().method)
    }

    @Test
    fun anInstancesErrorObjectIsNoFeed() = runBlocking {
        val refused = failure { ThreadsRssHub(FakeMeta { ok(fixture("rsshub_error.json")) }).account("https://rsshub.example.org", "zuck") }
        assertEquals(ThreadsFailure.UNREACHABLE, refused.failure)
        assertEquals(200, refused.code)
        val verify = failure { ThreadsRssHub(FakeMeta { ok(fixture("rsshub_error.json")) }).verify("https://rsshub.example.org") }
        assertEquals(ThreadsFailure.UNREACHABLE, verify.failure, "an instance that cannot serve the route does not pass its check")
        val empty = ThreadsRssHub(FakeMeta { ok("""{"version":"https://jsonfeed.org/version/1.1","title":"zuck","items":[]}""") }).account("https://rsshub.example.org", "zuck")
        assertTrue(empty.items.isEmpty())
    }

    @Test
    fun aWarningStaysAWarning() {
        val meta = FakeMeta { XResponse(200, """{"spam":true,"status":"fail"}""") }
        assertEquals(ThreadsFailure.THROTTLED, failure { direct(meta, cookies, time = time).searchUsers("maya") }.failure)
    }
}
