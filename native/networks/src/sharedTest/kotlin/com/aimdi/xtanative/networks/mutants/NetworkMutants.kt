package com.aimdi.xtanative.networks.mutants

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import org.jsoup.parser.Parser

// The mutation helpers (core/src/sharedTest) for a network's reader whose only deliberate failure is a
// NetworkRequestException: :core's tests, which compile the helpers too, cannot see that type.

/** [JsonMutants.assertReads], where the mutants of [json] may read as anything or fail with a [NetworkRequestException]. */
fun JsonMutants.assertReads(json: String, read: (String) -> Unit): Int = assertReads(json, { it is NetworkRequestException }, read)

/** [MarkupMutants.assertReads], where the mutants of [source] may read as anything or fail with a [NetworkRequestException]. */
fun MarkupMutants.assertReads(source: String, parser: () -> Parser, cap: Int = cap(), read: (String) -> Unit): Int =
    assertReads(source, parser, { it is NetworkRequestException }, cap, read = read)
