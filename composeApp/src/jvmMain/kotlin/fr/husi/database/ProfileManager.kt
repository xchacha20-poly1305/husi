package fr.husi.database

import androidx.sqlite.SQLiteException
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.RuleItem
import fr.husi.fmt.singbox.SingBoxConstants.ACTION_HIJACK_DNS
import fr.husi.fmt.singbox.SingBoxConstants.ACTION_REJECT
import fr.husi.fmt.singbox.SingBoxConstants.ACTION_ROUTE
import fr.husi.fmt.singbox.SingBoxConstants.ACTION_SNIFF
import fr.husi.fmt.singbox.SingBoxConstants.NetworkICMP
import fr.husi.fmt.singbox.SingBoxConstants.NetworkUDP
import fr.husi.ktx.applyDefaultValues
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.hijack_dns
import fr.husi.resources.route_clash_mode
import fr.husi.resources.route_direct_domain
import fr.husi.resources.route_direct_icmp
import fr.husi.resources.route_direct_ip
import fr.husi.resources.route_direct_lan
import fr.husi.resources.route_opt_block_ads
import fr.husi.resources.route_opt_block_quic
import fr.husi.resources.route_play_store
import fr.husi.resources.sniff
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.*

object ProfileManager {

    private val defaultGroupMutex = Mutex()
    private val repository get() = resolveRepository()

    suspend fun createProfile(groupId: Long, bean: AbstractBean): ProxyEntity {
        bean.applyDefaultValues()

        val profile = ProxyEntity(groupId = groupId).apply {
            id = 0
            val _ = putBean(bean)
            userOrder = SagerDatabase.proxyDao.nextOrder(groupId) ?: 1
        }
        profile.id = SagerDatabase.proxyDao.addProxy(profile)
        return profile
    }

    suspend fun updateProfile(profile: ProxyEntity) {
        val _ = SagerDatabase.proxyDao.updateProxy(profile)
    }

    suspend fun updateProfile(profiles: List<ProxyEntity>) {
        val _ = SagerDatabase.proxyDao.updateProxy(profiles)
    }

    suspend fun updateTraffic(profile: ProxyEntity, tx: Long?, rx: Long?) {
        val _ = SagerDatabase.proxyDao.updateTraffic(profile.id, tx, rx)
    }

    suspend fun deleteProfile(groupId: Long, profileId: Long) {
        if (SagerDatabase.proxyDao.deleteById(profileId) == 0) return
        if (DataStore.selectedProxy.get() == profileId) {
            DataStore.selectedProxy.set(0L)
        }
        if (SagerDatabase.proxyDao.countByGroup(groupId).first() > 1) {
            GroupManager.rearrange(groupId)
        }
    }

    suspend fun deleteProfiles(groupId: Long, profileIDs: List<Long>) {
        if (profileIDs.isEmpty()) return
        val _ = SagerDatabase.proxyDao.deleteProxies(profileIDs)
        if (profileIDs.contains(DataStore.selectedProxy.get())) {
            DataStore.selectedProxy.set(0L)
        }
        if (SagerDatabase.proxyDao.countByGroup(groupId).first() > 1) {
            GroupManager.rearrange(groupId)
        }
    }

    suspend fun getProfile(profileId: Long): ProxyEntity? {
        if (profileId == 0L) return null
        return try {
            SagerDatabase.proxyDao.getById(profileId)
        } catch (e: SQLiteException) {
            throw IOException(e)
        }
    }

    suspend fun getProfiles(profileIds: List<Long>): List<ProxyEntity> {
        if (profileIds.isEmpty()) return listOf()
        return try {
            SagerDatabase.proxyDao.getEntities(profileIds)
        } catch (e: SQLiteException) {
            throw IOException(e)
        }
    }

    suspend fun createRule(rule: RuleEntity, post: Boolean = true) {
        rule.userOrder = SagerDatabase.rulesDao.nextOrder() ?: 1
        rule.id = SagerDatabase.rulesDao.createRule(rule)
    }

    suspend fun updateRule(rule: RuleEntity) {
        SagerDatabase.rulesDao.updateRule(rule)
    }

    suspend fun deleteRule(ruleId: Long) {
        val _ = SagerDatabase.rulesDao.deleteById(ruleId)
    }

    suspend fun deleteRules(rules: List<RuleEntity>) {
        SagerDatabase.rulesDao.deleteRules(rules)
    }

    suspend fun deleteRulesByIds(ruleIds: List<Long>) {
        val _ = SagerDatabase.rulesDao.deleteByIds(ruleIds)
    }

    /**
     * Get all rules as a Flow with automatic initialization.
     *
     * This is a wrapper around [SagerDatabase.rulesDao.allRules] that ensures default rules
     * are created on first app launch. When the Flow is first collected, it checks if the
     * rule list is empty and creates the following rules.
     *
     * Always use this method instead of calling the DAO directly to ensure proper initialization.
     */
    fun getRules(): Flow<List<RuleEntity>> {
        return SagerDatabase.rulesDao.allRules().onStart {
            val currentRules = SagerDatabase.rulesDao.allRules().first()
            if (currentRules.isEmpty() && !DataStore.rulesFirstCreate.get()) {
                DataStore.rulesFirstCreate.set(true)
                createRule(
                    RuleEntity(
                        enabled = true,
                        name = repository.getString(Res.string.sniff),
                        action = ACTION_SNIFF,
                    ),
                )
                createRule(
                    RuleEntity(
                        enabled = true,
                        name = repository.getString(Res.string.hijack_dns),
                        protocol = setOf("dns"),
                        action = ACTION_HIJACK_DNS,
                    ),
                )
                createRule(
                    RuleEntity(
                        name = repository.getString(Res.string.route_clash_mode, RuleEntity.MODE_GLOBAL),
                        clashMode = RuleEntity.MODE_GLOBAL,
                        action = ACTION_ROUTE,
                        outbound = RuleEntity.OUTBOUND_PROXY,
                    ),
                )
                createRule(
                    RuleEntity(
                        name = repository.getString(Res.string.route_clash_mode, RuleEntity.MODE_DIRECT),
                        clashMode = RuleEntity.MODE_DIRECT,
                        action = ACTION_ROUTE,
                        outbound = RuleEntity.OUTBOUND_DIRECT,
                    ),
                )
                createRule(
                    RuleEntity(
                        enabled = true,
                        action = ACTION_ROUTE,
                        name = repository.getString(Res.string.route_direct_icmp),
                        network = setOf(NetworkICMP),
                        outbound = RuleEntity.OUTBOUND_DIRECT,
                    ),
                )
                createRule(
                    RuleEntity(
                        name = repository.getString(Res.string.route_opt_block_quic),
                        action = ACTION_REJECT,
                        protocol = setOf("quic"),
                        network = setOf(NetworkUDP),
                    ),
                )
                createRule(
                    RuleEntity(
                        name = repository.getString(Res.string.route_opt_block_ads),
                        action = ACTION_REJECT,
                        domains = "set+dns:geosite-category-ads-all",
                    ),
                )
                val walledCountry = mutableListOf("cn:中国")
                if (Locale.getDefault().country == Locale.US.country) {
                    // English users
                    walledCountry += "ir:Iran"
                }
                for (c in walledCountry) {
                    val country = c.substringBefore(":")
                    val displayCountry = c.substringAfter(":")
                    if (country == "cn") createRule(
                        RuleEntity(
                            name = repository.getString(Res.string.route_play_store, displayCountry),
                            action = ACTION_ROUTE,
                            domains = "set+dns:geosite-google-play",
                            outbound = RuleEntity.OUTBOUND_PROXY,
                        ),
                        false,
                    )
                    createRule(
                        RuleEntity(
                            name = repository.getString(Res.string.route_direct_domain, displayCountry),
                            action = ACTION_ROUTE,
                            domains = "set+dns:geosite-$country",
                            outbound = RuleEntity.OUTBOUND_DIRECT,
                        ),
                        false,
                    )
                    createRule(
                        RuleEntity(
                            name = repository.getString(Res.string.route_direct_ip, displayCountry),
                            action = ACTION_ROUTE,
                            ip = "set-dns:geoip-$country",
                            outbound = RuleEntity.OUTBOUND_DIRECT,
                        ),
                        false,
                    )
                }
                createRule(
                    RuleEntity(
                        name = repository.getString(Res.string.route_direct_lan),
                        action = ACTION_ROUTE,
                        ip = RuleItem.CONTENT_PRIVATE,
                        outbound = RuleEntity.OUTBOUND_DIRECT,
                    ),
                    false,
                )
            }
        }
    }

    fun enabledRules(): Flow<List<RuleEntity>> {
        return getRules().map {
            it.filter { it.enabled }
        }
    }

    /**
     * Get all groups as a Flow with automatic initialization.
     *
     * This is a wrapper around [SagerDatabase.groupDao.allGroups] that ensures at least one
     * group exists. When the Flow is first collected, it checks if the group list is empty
     * and creates a default ungrouped group if needed.
     *
     * Always use this method instead of calling the DAO directly to ensure proper initialization.
     */
    fun getGroups(): Flow<List<ProxyGroup>> {
        return SagerDatabase.groupDao.allGroups().onStart {
            val _ = ensureDefaultGroupId()
        }
    }

    suspend fun ensureDefaultGroupId(): Long = defaultGroupMutex.withLock {
        SagerDatabase.groupDao.firstGroupId()
            ?: SagerDatabase.groupDao.ungroupedId()
            ?: SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
    }

}
