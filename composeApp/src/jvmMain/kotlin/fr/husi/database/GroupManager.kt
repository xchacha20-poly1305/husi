package fr.husi.database

import fr.husi.GroupType
import fr.husi.bg.SubscriptionUpdater
import fr.husi.ktx.applyDefaultValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object GroupManager {

    suspend fun clearGroup(groupId: Long) {
        DataStore.selectedProxy.set(0L)
        val _ = SagerDatabase.proxyDao.deleteAll(groupId)
    }

    suspend fun rearrange(groupId: Long) {
        val entities = withContext(Dispatchers.IO) {
            SagerDatabase.proxyDao.getByGroup(groupId).first()
        }
        for (index in entities.indices) {
            entities[index].userOrder = (index + 1).toLong()
        }
        withContext(Dispatchers.IO) {
            SagerDatabase.proxyDao.updateProxy(entities)
        }
    }

    suspend fun createGroup(group: ProxyGroup): ProxyGroup {
        group.userOrder = SagerDatabase.groupDao.nextOrder() ?: 1
        group.id = SagerDatabase.groupDao.createGroup(group.applyDefaultValues())
        if (group.type == GroupType.SUBSCRIPTION) {
            SubscriptionUpdater.reconfigureUpdater()
        }
        return group
    }

    suspend fun updateGroup(group: ProxyGroup) {
        SagerDatabase.groupDao.updateGroup(group)
        if (group.type == GroupType.SUBSCRIPTION) {
            SubscriptionUpdater.reconfigureUpdater()
        }
    }

    suspend fun deleteGroup(groupId: Long) {
        val _ = SagerDatabase.groupDao.deleteById(groupId)
        SagerDatabase.proxyDao.deleteByGroup(groupId)
        SubscriptionUpdater.reconfigureUpdater()
    }

    suspend fun deleteGroup(group: List<Long>) {
        val _ = SagerDatabase.groupDao.deleteByIds(group)
        SagerDatabase.proxyDao.deleteByGroup(group.toLongArray())
        SubscriptionUpdater.reconfigureUpdater()
    }

}
