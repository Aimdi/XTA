package com.aimdi.xtanative.services.translation

import com.aimdi.xtanative.services.ai.AiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TranslationFailuresTest {
    @Test
    fun anAnswersStatusSaysWhatWentWrong() {
        assertEquals(TranslationFailure.REFUSED, failureOf(401, ""))
        assertEquals(TranslationFailure.REFUSED, failureOf(403, ""))
        assertEquals(TranslationFailure.RATE_LIMITED, failureOf(429, ""))
        assertEquals(TranslationFailure.RATE_LIMITED, failureOf(456, ""), "DeepL's quota is spent")
        assertEquals(TranslationFailure.UNSUPPORTED_LANGUAGE, failureOf(400, "Target LANGUAGE is not supported"))
        assertEquals(TranslationFailure.REFUSED, failureOf(400, "Invalid API key"))
        assertEquals(TranslationFailure.REFUSED, failureOf(400, "missing apikey"))
        assertEquals(TranslationFailure.BAD_ANSWER, failureOf(400, "malformed"))
        assertEquals(TranslationFailure.BAD_ANSWER, failureOf(500, "language"), "a language only counts on a 400")
    }

    @Test
    fun anAiFailureReadsAsATranslationsAndKeepsItsCause() {
        val notSet = AiException(AiException.Reason.NOT_CONFIGURED)
        assertEquals(TranslationFailure.NOT_CONFIGURED, notSet.asTranslation().failure)
        assertSame(notSet, notSet.asTranslation().cause)
        assertEquals(TranslationFailure.NOT_CONFIGURED, AiException(AiException.Reason.INVALID_ADDRESS).asTranslation().failure)
        assertEquals(TranslationFailure.UNREACHABLE, AiException(AiException.Reason.TIMEOUT).asTranslation().failure)
        assertEquals(TranslationFailure.RATE_LIMITED, AiException(AiException.Reason.HTTP, 429).asTranslation().failure)
        assertEquals(TranslationFailure.REFUSED, AiException(AiException.Reason.HTTP, 401).asTranslation().failure)
        assertEquals(TranslationFailure.BAD_ANSWER, AiException(AiException.Reason.HTTP).asTranslation().failure, "no status")
    }
}
