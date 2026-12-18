package fr.husi.ui

import fr.husi.GroupType
import fr.husi.SubscriptionType
import fr.husi.database.DataStore
import fr.husi.database.GroupManager
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyGroup
import fr.husi.database.SubscriptionBean
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.group.GroupUpdater
import fr.husi.ktx.b64Decode
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.defaultOr
import fr.husi.ktx.parseProxies
import fr.husi.ktx.zlibDecompress
import io.github.xchacha20_poly1305.kpuri.Url

sealed interface ImportLinkPreview {
    object Ignore : ImportLinkPreview
    class Subscription(val group: ProxyGroup) : ImportLinkPreview
    class Profiles(val proxies: List<AbstractBean>) : ImportLinkPreview
}

fun isSubscriptionUri(uri: String): Boolean {
    return uri.startsWith("sing-box://import-remote-profile?") ||
            uri.startsWith("husi://subscription?")
}

class ImportLinkInteractor {

    suspend fun parseUri(uri: String): ImportLinkPreview {
        return if (isSubscriptionUri(uri)) {
            val group = parseSubscription(uri)
            if (group == null) ImportLinkPreview.Ignore else ImportLinkPreview.Subscription(group)
        } else {
            ImportLinkPreview.Profiles(parseProfiles(uri))
        }
    }

    fun parseSubscription(uri: String): ProxyGroup? {
        if (
            uri.startsWith("husi://") && !uri.startsWith("husi://subscription?") ||
            uri.startsWith("sing-box://") && !uri.startsWith("sing-box://import-remote-profile?")
        ) {
            return null
        }

        val urlForQuery = Url.parse(uri)
        val group: ProxyGroup
        val url = defaultOr(
            "",
            { urlForQuery.queryParameter("url") },
            {
                when (urlForQuery.scheme) {
                    "http", "https" -> uri
                    else -> null
                }
            },
        )
        if (url.isNotBlank()) {
            group = ProxyGroup(type = GroupType.SUBSCRIPTION)
            group.subscription = SubscriptionBean().apply {
                // cleartext format
                link = url
                type = when (urlForQuery.queryParameter("type")?.lowercase()) {
                    "oocv1" -> SubscriptionType.OOCv1
                    "sip008" -> SubscriptionType.SIP008
                    else -> SubscriptionType.RAW
                }
            }

            group.name = defaultOr(
                "",
                { urlForQuery.queryParameter("name") },
                { urlForQuery.fragment },
            )
        } else {
            val data =
                uri.substringAfter('?', "").substringBefore('#').blankAsNull() ?: return null
            group = BeanConverters.deserialize(
                ProxyGroup().apply { export = true },
                data.b64Decode().zlibDecompress(),
            ).apply {
                export = false
            }
        }

        if (group.name.isNullOrBlank() && group.subscription?.link.isNullOrBlank() && group.subscription?.token.isNullOrBlank()) {
            return null
        }
        group.name = group.name.blankAsNull() ?: ("Subscription #" + System.currentTimeMillis())
        return group
    }

    suspend fun parseProfiles(uri: String): List<AbstractBean> {
        return parseProxies(uri)
    }

    suspend fun createSubscriptionGroup(group: ProxyGroup): ProxyGroup {
        return GroupManager.createGroup(group)
    }

    suspend fun importSubscription(group: ProxyGroup) {
        val createdGroup = createSubscriptionGroup(group)
        val _ = GroupUpdater.executeUpdate(createdGroup, true)
    }

    suspend fun importProfiles(proxies: List<AbstractBean>): Int {
        val targetId = DataStore.selectedGroupForImport()
        for (proxy in proxies) {
            val _ = ProfileManager.createProfile(targetId, proxy)
        }
        DataStore.selectedGroup.set(targetId)
        return proxies.size
    }
}
