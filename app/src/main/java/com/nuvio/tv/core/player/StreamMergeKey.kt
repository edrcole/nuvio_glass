package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.Stream

/** Tells one listed link from another, the same way for every copy of it a search delivers. */
internal fun Stream.badgeMergeKey(): String {
    infoHash?.lowercase()?.let { hash -> return "$addonName|$hash:${fileIdx ?: ""}" }
    // Use the playable URL as primary key - but for streams without a playable URL
    // (e.g. statistic/informational entries that only have externalUrl), fall back
    // to name+title+description to avoid all such streams collapsing to one key.
    val playableUrl = url ?: clientResolve?.let { resolve ->
        resolve.stream?.raw?.filename ?: resolve.infoHash
    }
    if (playableUrl != null) {
        val nameSuffix = name?.takeIf { it.isNotBlank() }?.let { "|$it" } ?: ""
        return "$addonName|$playableUrl$nameSuffix"
    }
    return "$addonName|${name}:${title}:${description?.hashCode() ?: 0}"
}
