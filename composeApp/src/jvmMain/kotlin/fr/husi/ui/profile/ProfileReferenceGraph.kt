package fr.husi.ui.profile

import fr.husi.database.ProxyEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.internal.resolveMembers
import fr.husi.fmt.singbox.referenceParameters
import kotlinx.coroutines.flow.first

private suspend fun ProxyEntity.directProfileReferences(): List<ProxyEntity> =
    when (val bean = requireBean()) {
        is ChainBean -> SagerDatabase.proxyDao.getEntities(bean.proxies)
        is ProxySetBean -> bean.resolveMembers(id)

        else -> emptyList()
    }

internal val ProxyEntity.requiresFirstHop: Boolean
    get() = type == ProxyEntity.TYPE_TAILSCALE || type == ProxyEntity.TYPE_TAILCAT

internal suspend fun ProxyEntity.containsFirstHopOnlyProfile(): Boolean {
    val visited = mutableSetOf<Long>()
    suspend fun visit(profile: ProxyEntity): Boolean {
        if (!visited.add(profile.id)) return false
        return profile.requiresFirstHop || profile.directProfileReferences().any { visit(it) }
    }
    return visit(this)
}

private suspend fun collectProfileReferenceIds(
    roots: Iterable<ProxyEntity>,
): Set<Long> {
    val references = LinkedHashSet<Long>()

    suspend fun visit(entity: ProxyEntity) {
        if (!references.add(entity.id)) return
        for (referencedProfile in entity.directProfileReferences()) {
            visit(referencedProfile)
        }
    }

    for (root in roots) {
        visit(root)
    }
    return references
}

internal suspend fun ProxyEntity.profileReferenceIds(): Set<Long> {
    return collectProfileReferenceIds(listOf(this))
}

internal suspend fun ProxyEntity.containsProfileReference(targetId: Long): Boolean {
    return targetId in profileReferenceIds()
}

internal suspend fun proxySetsExpanding(proxySetId: Long): Set<Long> {
    val expandersByTarget = HashMap<Long, MutableList<Long>>()
    for (entity in SagerDatabase.proxyDao.getByType(ProxyEntity.TYPE_PROXY_SET)) {
        val bean = entity.proxySetBean ?: continue
        for (provider in bean.providers) {
            if (provider is ProxySetBean.Provider.Members) {
                expandersByTarget.getOrPut(provider.proxySetID) { mutableListOf() }.add(entity.id)
            }
        }
    }

    val expanders = LinkedHashSet<Long>()
    val pending = ArrayDeque(listOf(proxySetId))
    while (pending.isNotEmpty()) {
        for (expander in expandersByTarget[pending.removeFirst()].orEmpty()) {
            if (expander != proxySetId && expanders.add(expander)) {
                pending.add(expander)
            }
        }
    }
    return expanders
}

// Only explicit peer selections depend on a tag. Expansions point to the set that owns
// the selection, so checking the direct edges also covers nested chains and sets.
internal suspend fun findWireGuardPeerReference(
    profileId: Long,
    removedTags: Set<String>,
): Pair<String, String>? {
    for (entity in SagerDatabase.proxyDao.getByType(ProxyEntity.TYPE_CHAIN)) {
        val chain = entity.chainBean ?: continue
        for ([index, id] in chain.proxies.withIndex()) {
            if (id != profileId) continue
            val peer = chain.hopParametersAt(index).peer
            if (peer in removedTags) {
                return peer to entity.displayName()
            }
        }
    }
    for (entity in SagerDatabase.proxyDao.getByType(ProxyEntity.TYPE_PROXY_SET)) {
        for (provider in entity.proxySetBean?.providers.orEmpty()) {
            if (provider !is ProxySetBean.Provider.Single || provider.id != profileId) continue
            val peer = provider.outboundParameters.peer
            if (peer in removedTags) {
                return peer to entity.displayName()
            }
        }
    }
    for (rule in SagerDatabase.rulesDao.allRules().first()) {
        if (rule.outbound != profileId) continue
        val peer = rule.referenceParameters().peer
        if (peer in removedTags) {
            return peer to rule.displayName()
        }
    }
    return null
}
