package lamp.app

import lamp.core.protocol.Protocol

internal data class LampEndpoint(val ip: String, val port: Int) {
    val key: String get() = "$ip:$port"
    companion object {
        fun parse(input: String, defaultPort: Int = Protocol.UDP_PORT): LampEndpoint? {
            val parts = input.trim().split(':')
            if (parts.size !in 1..2 || !Protocol.isIpv4(parts[0])) return null
            val port = if (parts.size == 1) defaultPort else {
                val raw = parts[1]
                if (raw.isEmpty() || raw.any { it !in '0'..'9' }) return null
                raw.toIntOrNull() ?: return null
            }
            return if (port in 1..65535) LampEndpoint(parts[0], port) else null
        }
    }
}

/** Unsent star changes overlay the confirmed flags. A read explicitly replaces the draft. */
internal data class FavoriteChoice(
    val remote: Set<Int> = emptySet(),
    val added: Set<Int> = emptySet(),
    val removed: Set<Int> = emptySet(),
) {
    val selected: Set<Int> get() = (remote + added) - removed

    fun toggle(id: Int): FavoriteChoice {
        require(id in 0 until Protocol.EFFECT_COUNT)
        return if (id in selected) copy(added = added - id, removed = removed + id)
        else copy(added = added + id, removed = removed - id)
    }

    fun observed(flags: List<Boolean>, replace: Boolean = false): FavoriteChoice {
        require(flags.size == Protocol.EFFECT_COUNT)
        val set = flags.mapIndexedNotNull { id, on -> id.takeIf { on } }.toSet()
        return if (replace) FavoriteChoice(set) else copy(remote = set)
    }
}
