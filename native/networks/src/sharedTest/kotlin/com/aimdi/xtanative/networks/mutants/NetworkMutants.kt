package com.aimdi.xtanative.networks.mutants

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.NetworkRequestException

/**
 * [JsonMutants.assertReads] for a network's reader whose only deliberate
 * failure is a [NetworkRequestException]: the mutants of [json] may read as
 * anything or fail with one, never otherwise. :core's tests, which compile
 * [JsonMutants] too, cannot see that type, so a network names it here.
 */
fun JsonMutants.assertReads(json: String, read: (String) -> Unit): Int = assertReads(json, { it is NetworkRequestException }, read)
