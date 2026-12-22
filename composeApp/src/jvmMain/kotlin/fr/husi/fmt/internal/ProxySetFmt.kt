package fr.husi.fmt.internal

import fr.husi.database.ProxyEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.OutboundReference
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.ktx.blankAsNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class ResolvedProxySetMember(
    val entity: ProxyEntity,
    val parameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
)

private data class MemberDedupKey(
    val entityId: Long,
    val parameters: OutboundRefParameters,
)

private fun ResolvedProxySetMember.dedupKey(): MemberDedupKey = MemberDedupKey(
    entityId = entity.id,
    parameters = parameters.canonicalForDedup(entity),
)

/**
 * Resolves every provider into an ordered list of distinct `(entity, parameters)` references,
 * normalizing WireGuard peer-0 collisions against plain endpoint references.
 *
 * @param strict fails on a missing reference or a circular [ProxySetBean.Provider.Members] expansion;
 * otherwise those are skipped, which suits validating a profile while it is being edited.
 */
suspend fun ProxySetBean.resolveMemberReferences(
    selfId: Long,
    strict: Boolean = false,
): List<ResolvedProxySetMember> = collectMemberReferences(listOf(selfId), strict)
    .distinctBy { it.dedupKey() }

/**
 * Resolves the distinct [ProxyEntity] targets referenced by this proxy set.
 *
 * @param strict fails on a missing reference or a circular [ProxySetBean.Provider.Members] expansion;
 * otherwise those are skipped, which suits validating a profile while it is being edited.
 */
suspend fun ProxySetBean.resolveMembers(
    selfId: Long,
    strict: Boolean = false,
): List<ProxyEntity> = resolveMemberReferences(selfId, strict)
    .map { it.entity }
    .distinctBy { it.id }

/**
 * @param expansionPath lists the proxy sets being expanded, ending with this one.
 * Collected groups leave this set out, and expanded sets leave out every set on the path,
 * so `A = Members(B)` works while `B` itself contains `A`.
 */
private suspend fun ProxySetBean.collectMemberReferences(
    expansionPath: List<Long>,
    strict: Boolean,
): List<ResolvedProxySetMember> {
    val selfId = expansionPath.last()
    val members = mutableListOf<ResolvedProxySetMember>()
    for (provider in providers) {
        when (provider) {
            is ProxySetBean.Provider.Single -> {
                val entities = withContext(Dispatchers.IO) {
                    SagerDatabase.proxyDao.getEntities(listOf(provider.id))
                }
                if (strict && entities.isEmpty()) {
                    error("Missing proxy reference in proxy set $selfId: ${provider.id}")
                }
                for (entity in entities) {
                    members.add(
                        ResolvedProxySetMember(
                            entity = entity,
                            parameters = if (strict) {
                                provider.outboundParameters.checkedFor(entity, "Proxy set '${displayName()}'")
                            } else {
                                provider.outboundParameters.effectiveFor(entity)
                            },
                        ),
                    )
                }
            }

            is ProxySetBean.Provider.Group -> {
                for (entity in provider.collect()) {
                    if (entity.id != selfId) {
                        members.add(ResolvedProxySetMember(entity))
                    }
                }
            }

            is ProxySetBean.Provider.Members -> {
                members.addAll(provider.expand(expansionPath, strict))
            }
        }
    }
    return members
}

private suspend fun ProxySetBean.Provider.Group.collect(): List<ProxyEntity> {
    val filter = filterNotRegex.blankAsNull()?.toRegex()
    val entities = withContext(Dispatchers.IO) {
        SagerDatabase.proxyDao.getByGroup(groupID).first()
    }
    if (filter == null) return entities
    return entities.filter { filter.containsMatchIn(it.displayName()) }
}

private suspend fun ProxySetBean.Provider.Members.expand(
    expansionPath: List<Long>,
    strict: Boolean,
): List<ResolvedProxySetMember> {
    if (proxySetID in expansionPath) {
        if (!strict) return emptyList()
        val cycle = (expansionPath.dropWhile { it != proxySetID } + proxySetID)
            .joinToString(" -> ")
        error("Circular proxy set expansion: $cycle")
    }
    val target = withContext(Dispatchers.IO) {
        SagerDatabase.proxyDao.getById(proxySetID)
    }?.proxySetBean
    if (target == null) {
        if (strict) {
            error("Missing proxy set reference in proxy set ${expansionPath.last()}: $proxySetID")
        }
        return emptyList()
    }
    return target.collectMemberReferences(expansionPath + proxySetID, strict)
        .filter { it.entity.id !in expansionPath }
}

fun buildSingBoxOutboundProxySetBean(
    bean: ProxySetBean,
    outbounds: List<OutboundReference>,
): SingBoxOptions.Outbound {
    return when (bean.management) {
        ProxySetBean.MANAGEMENT_SELECTOR -> SingBoxOptions.Outbound_SelectorOptions().apply {
            type = SingBoxConstants.TYPE_SELECTOR
            this.outbounds = outbounds.toMutableList()
            interrupt_exist_connections = bean.interruptExistConnections
        }

        ProxySetBean.MANAGEMENT_URLTEST -> SingBoxOptions.Outbound_URLTestOptions().apply {
            type = SingBoxConstants.TYPE_URLTEST
            this.outbounds = outbounds.toMutableList()
            url = bean.testURL
            interval = bean.interval
            tolerance = bean.testTolerance
            idle_timeout = bean.testIdleTimeout
            interrupt_exist_connections = bean.interruptExistConnections
        }

        ProxySetBean.MANAGEMENT_BALANCER -> SingBoxOptions.Outbound_BalancerOptions().apply {
            type = SingBoxConstants.TYPE_BALANCER
            this.outbounds = outbounds.toMutableList()
            interval = bean.interval.blankAsNull()
        }

        else -> throw IllegalStateException()
    }
}
