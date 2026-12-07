package com.aimdi.xtanative.networks.threads

import kotlinx.serialization.json.JsonObject

/** A guest GraphQL query: its doc id, the name threads.com sends it under, its variables, and any form fields its client adds. */
internal data class GuestQuery(
    val docId: String,
    val name: String,
    val variables: JsonObject,
    val extraForm: List<Pair<String, String>> = emptyList(),
) {
    companion object {
        /** The form fields threads.com's Relay client adds to a query it names. */
        fun relayForm(name: String) = listOf("fb_api_caller_class" to "RelayModern", "fb_api_req_friendly_name" to name, "server_timestamps" to "true")
    }
}
