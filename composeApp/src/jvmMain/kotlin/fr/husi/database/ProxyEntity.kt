@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.database

import androidx.room3.Delete
import androidx.room3.Entity
import androidx.room3.Ignore
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import fr.husi.ProtocolProvider
import fr.husi.database.preference.getBlocking
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.Serializable
import fr.husi.fmt.anytls.AnyTLSBean
import fr.husi.fmt.anytls.toUri
import fr.husi.fmt.buildConfig
import fr.husi.fmt.buildSingBoxOutbound
import fr.husi.fmt.config.ConfigBean
import fr.husi.fmt.direct.DirectBean
import fr.husi.fmt.http.HttpBean
import fr.husi.fmt.http.toUri
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.fmt.hysteria.buildHysteriaConfig
import fr.husi.fmt.hysteria.canUseSingBox
import fr.husi.fmt.hysteria.toUri
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.juicity.JuicityBean
import fr.husi.fmt.juicity.buildJuicityConfig
import fr.husi.fmt.juicity.toUri
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.mieru.MieruBean
import fr.husi.fmt.mieru.buildMieruConfig
import fr.husi.fmt.mieru.toUri
import fr.husi.fmt.naive.NaiveBean
import fr.husi.fmt.naive.buildNaiveConfig
import fr.husi.fmt.naive.toUri
import fr.husi.fmt.netbird.NetBirdBean
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openvpn.OpenVPNBean
import fr.husi.fmt.plugin.CustomPluginBean
import fr.husi.fmt.plugin.CustomPluginRenderContext
import fr.husi.fmt.plugin.buildCustomPluginConfig
import fr.husi.fmt.plugin.readPluginCaInfo
import fr.husi.fmt.plugin.renderCommandArgs
import fr.husi.fmt.plugin.renderEnvironment
import fr.husi.fmt.plugin.sanitizedConfigFileName
import fr.husi.fmt.protectPath
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowquic.buildShadowQUICConfig
import fr.husi.fmt.shadowquic.toUri
import fr.husi.fmt.shadowsocks.ShadowsocksBean
import fr.husi.fmt.shadowsocks.toUri
import fr.husi.fmt.shadowtls.ShadowTLSBean
import fr.husi.fmt.snell.SnellBean
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.socks.toUri
import fr.husi.fmt.ssh.SSHBean
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.tailscale.TailcatBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.toUniversalLink
import fr.husi.fmt.trojan.TrojanBean
import fr.husi.fmt.trusttunnel.TrustTunnelBean
import fr.husi.fmt.trusttunnel.toUri
import fr.husi.fmt.tuic.TuicBean
import fr.husi.fmt.tuic.toUri
import fr.husi.fmt.v2ray.VLESSBean
import fr.husi.fmt.v2ray.VMessBean
import fr.husi.fmt.v2ray.toUriVMessVLESSTrojan
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.invariantPathString
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import androidx.room3.Dao as RoomDao

@Entity(
    tableName = "proxy_entities", indices = [Index("groupId", name = "groupId")],
)
data class ProxyEntity(
    @PrimaryKey(autoGenerate = true) var id: Long = 0L,
    var groupId: Long = 0L,
    var type: Int = 0,
    var userOrder: Long = 0L,
    var tx: Long = 0L,
    var rx: Long = 0L,
    var status: Int = STATUS_INITIAL,
    var ping: Int = 0,
    var error: String? = null,
    var socksBean: SOCKSBean? = null,
    var httpBean: HttpBean? = null,
    var ssBean: ShadowsocksBean? = null,
    var vmessBean: VMessBean? = null,
    var vlessBean: VLESSBean? = null,
    var trojanBean: TrojanBean? = null,
    var mieruBean: MieruBean? = null,
    var naiveBean: NaiveBean? = null,
    var hysteriaBean: HysteriaBean? = null,
    var tuicBean: TuicBean? = null,
    var juicityBean: JuicityBean? = null,
    var sshBean: SSHBean? = null,
    var wgBean: WireGuardBean? = null,
    var openConnectBean: OpenConnectBean? = null,
    var openVPNBean: OpenVPNBean? = null,
    var ikev2Bean: IKEv2Bean? = null,
    var sstpBean: SSTPBean? = null,
    var masqueBean: MASQUEBean? = null,
    var netBirdBean: NetBirdBean? = null,
    var tailscaleBean: TailscaleBean? = null,
    var tailcatBean: TailcatBean? = null,
    var shadowTLSBean: ShadowTLSBean? = null,
    var directBean: DirectBean? = null,
    var anyTLSBean: AnyTLSBean? = null,
    var shadowQUICBean: ShadowQUICBean? = null,
    var trustTunnelBean: TrustTunnelBean? = null,
    var snellBean: SnellBean? = null,
    var proxySetBean: ProxySetBean? = null,
    var chainBean: ChainBean? = null,
    var configBean: ConfigBean? = null,
    var customPluginBean: CustomPluginBean? = null,
) : Serializable() {

    companion object {
        const val TYPE_SOCKS = 0
        const val TYPE_HTTP = 1
        const val TYPE_SS = 2
        const val TYPE_VMESS = 4
        const val TYPE_VLESS = 5
        const val TYPE_TROJAN = 6
        const val TYPE_TROJAN_GO = 7 // Deleted
        const val TYPE_CHAIN = 8
        const val TYPE_NAIVE = 9
        const val TYPE_HYSTERIA = 15
        const val TYPE_SSH = 17
        const val TYPE_WG = 18
        const val TYPE_SHADOWTLS = 19
        const val TYPE_TUIC = 20
        const val TYPE_MIERU = 21
        const val TYPE_JUICITY = 22
        const val TYPE_DIRECT = 23
        const val TYPE_ANYTLS = 24
        const val TYPE_SHADOWQUIC = 25
        const val TYPE_PROXY_SET = 26
        const val TYPE_TRUST_TUNNEL = 27
        const val TYPE_SNELL = 28
        const val TYPE_OPENCONNECT = 29
        const val TYPE_OPENVPN = 30
        const val TYPE_MASQUE = 31
        const val TYPE_TAILSCALE = 32
        const val TYPE_TAILCAT = 33
        const val TYPE_IKEV2 = 34
        const val TYPE_SSTP = 35
        const val TYPE_NETBIRD = 36
        const val TYPE_CUSTOM_PLUGIN = 997
        const val TYPE_CONFIG = 998
        const val TYPE_NEKO = 999 // Deleted

        /** Plugin not found or not support this ping type */
        const val STATUS_INVALID = -1
        const val STATUS_INITIAL = 0
        const val STATUS_AVAILABLE = 1

        /** Unclear */
        const val STATUS_UNREACHABLE = 2

        /** Has obvious error */
        const val STATUS_UNAVAILABLE = 3

        @JvmField
        val CREATOR = object : CREATOR<ProxyEntity>() {

            override fun newInstance(): ProxyEntity {
                return ProxyEntity()
            }

            override fun newArray(size: Int): Array<ProxyEntity?> {
                return arrayOfNulls(size)
            }
        }
    }

    @Ignore
    @Transient
    var dirty: Boolean = false

    override fun initializeDefaultValues() {
    }

    override fun serializeToBuffer(output: BinaryOutput) {
        output.writeInt(1)

        output.writeLong(id)
        output.writeLong(groupId)
        output.writeInt(type)
        output.writeLong(userOrder)
        output.writeLong(tx)
        output.writeLong(rx)
        output.writeInt(status)
        output.writeInt(ping)
        output.writeString(error)

        val data = BeanConverters.serialize(requireBean())
        output.writeVarInt(data.size, true)
        output.writeBytes(data)

        output.writeBoolean(dirty)
    }

    override fun deserializeFromBuffer(input: BinaryInput) {
        val version = input.readInt()

        id = input.readLong()
        groupId = input.readLong()
        type = input.readInt()
        userOrder = input.readLong()
        tx = input.readLong()
        rx = input.readLong()
        status = input.readInt()
        ping = input.readInt()
        if (version < 1) {
            // useless uuid
            val _ = input.readString()
        }
        error = input.readNullableString()
        putByteArray(input.readBytes(input.readVarInt(true)))

        dirty = input.readBoolean()
    }


    fun putByteArray(byteArray: ByteArray) {
        when (type) {
            TYPE_SOCKS -> socksBean = BeanConverters.socksDeserialize(byteArray)
            TYPE_HTTP -> httpBean = BeanConverters.httpDeserialize(byteArray)
            TYPE_SS -> ssBean = BeanConverters.shadowsocksDeserialize(byteArray)
            TYPE_SNELL -> snellBean = BeanConverters.snellDeserialize(byteArray)
            TYPE_VMESS -> vmessBean = BeanConverters.vmessDeserialize(byteArray)
            TYPE_VLESS -> vlessBean = BeanConverters.vlessDeserialize(byteArray)
            TYPE_TROJAN -> trojanBean = BeanConverters.trojanDeserialize(byteArray)
            TYPE_MIERU -> mieruBean = BeanConverters.mieruDeserialize(byteArray)
            TYPE_NAIVE -> naiveBean = BeanConverters.naiveDeserialize(byteArray)
            TYPE_HYSTERIA -> hysteriaBean = BeanConverters.hysteriaDeserialize(byteArray)
            TYPE_SSH -> sshBean = BeanConverters.sshDeserialize(byteArray)
            TYPE_WG -> wgBean = BeanConverters.wireguardDeserialize(byteArray)
            TYPE_OPENCONNECT -> openConnectBean = BeanConverters.openConnectDeserialize(byteArray)
            TYPE_OPENVPN -> openVPNBean = BeanConverters.openVPNDeserialize(byteArray)
            TYPE_IKEV2 -> ikev2Bean = BeanConverters.ikev2Deserialize(byteArray)
            TYPE_SSTP -> sstpBean = BeanConverters.sstpDeserialize(byteArray)
            TYPE_MASQUE -> masqueBean = BeanConverters.masqueDeserialize(byteArray)
            TYPE_NETBIRD -> netBirdBean = BeanConverters.netBirdDeserialize(byteArray)
            TYPE_TAILSCALE -> tailscaleBean = BeanConverters.tailscaleDeserialize(byteArray)
            TYPE_TAILCAT -> tailcatBean = BeanConverters.tailcatDeserialize(byteArray)
            TYPE_TUIC -> tuicBean = BeanConverters.tuicDeserialize(byteArray)
            TYPE_JUICITY -> juicityBean = BeanConverters.juicityDeserialize(byteArray)
            TYPE_DIRECT -> directBean = BeanConverters.directDeserialize(byteArray)
            TYPE_SHADOWTLS -> shadowTLSBean = BeanConverters.shadowTLSDeserialize(byteArray)
            TYPE_ANYTLS -> anyTLSBean = BeanConverters.anyTLSDeserialize(byteArray)
            TYPE_SHADOWQUIC -> shadowQUICBean = BeanConverters.shadowQUICDeserialize(byteArray)
            TYPE_PROXY_SET -> proxySetBean = BeanConverters.proxySetDeserialize(byteArray)
            TYPE_TRUST_TUNNEL -> trustTunnelBean = BeanConverters.trustTunnelDeserialize(byteArray)
            TYPE_CHAIN -> chainBean = BeanConverters.chainDeserialize(byteArray)
            TYPE_CONFIG -> configBean = BeanConverters.configDeserialize(byteArray)
            TYPE_CUSTOM_PLUGIN -> customPluginBean = BeanConverters.customPluginDeserialize(byteArray)
        }
    }

    fun displayName() = requireBean().displayName()
    fun displayAddress() = requireBean().displayAddress()
    fun displayNameForService(): String {
        val profileName = displayName()
        val groupName = ifOrNull(DataStore.showGroupInNotification.getBlocking()) {
            runBlocking {
                SagerDatabase.groupDao.getById(groupId).firstOrNull()?.displayName()
            }
        }
        return if (groupName == null) profileName else "[$groupName] $profileName"
    }

    fun requireBean(): AbstractBean {
        return when (type) {
            TYPE_SOCKS -> socksBean
            TYPE_HTTP -> httpBean
            TYPE_SS -> ssBean
            TYPE_SNELL -> snellBean
            TYPE_VMESS -> vmessBean
            TYPE_VLESS -> vlessBean
            TYPE_TROJAN -> trojanBean
            TYPE_MIERU -> mieruBean
            TYPE_NAIVE -> naiveBean
            TYPE_HYSTERIA -> hysteriaBean
            TYPE_SSH -> sshBean
            TYPE_WG -> wgBean
            TYPE_OPENCONNECT -> openConnectBean
            TYPE_OPENVPN -> openVPNBean
            TYPE_IKEV2 -> ikev2Bean
            TYPE_SSTP -> sstpBean
            TYPE_MASQUE -> masqueBean
            TYPE_NETBIRD -> netBirdBean
            TYPE_TAILSCALE -> tailscaleBean
            TYPE_TAILCAT -> tailcatBean
            TYPE_TUIC -> tuicBean
            TYPE_JUICITY -> juicityBean
            TYPE_DIRECT -> directBean
            TYPE_ANYTLS -> anyTLSBean
            TYPE_SHADOWQUIC -> shadowQUICBean
            TYPE_SHADOWTLS -> shadowTLSBean
            TYPE_PROXY_SET -> proxySetBean
            TYPE_TRUST_TUNNEL -> trustTunnelBean
            TYPE_CHAIN -> chainBean
            TYPE_CONFIG -> configBean
            TYPE_CUSTOM_PLUGIN -> customPluginBean
            else -> error("Undefined type $type")
        } ?: error("Null $type profile")
    }

    /** Determines if has internal link. */
    fun haveLink(): Boolean = when (type) {
        TYPE_PROXY_SET -> false
        TYPE_CHAIN -> false
        TYPE_DIRECT -> false
        TYPE_CUSTOM_PLUGIN -> false
        else -> true
    }

    /** Determines if has standard link. */
    fun haveStandardLink(): Boolean = when (type) {
        TYPE_SSH -> false
        TYPE_WG -> false
        TYPE_SHADOWTLS -> false
        TYPE_PROXY_SET -> false
        TYPE_CHAIN -> false
        TYPE_CONFIG -> false
        TYPE_CUSTOM_PLUGIN -> false
        TYPE_SNELL -> false
        TYPE_MASQUE -> false
        TYPE_NETBIRD -> false
        TYPE_TAILSCALE -> false
        TYPE_TAILCAT -> false
        TYPE_SSTP -> false
        TYPE_SHADOWQUIC -> shadowQUICBean!!.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
        else -> true
    }

    fun toStdLink(): String = with(requireBean()) {
        when (this) {
            is SOCKSBean -> toUri()
            is HttpBean -> toUri()
            is ShadowsocksBean -> toUri()
            is VMessBean -> toUriVMessVLESSTrojan()
            is VLESSBean -> toUriVMessVLESSTrojan()
            is TrojanBean -> toUriVMessVLESSTrojan()
            is NaiveBean -> toUri()
            is HysteriaBean -> toUri()
            is TuicBean -> toUri()
            is JuicityBean -> toUri()
            is MieruBean -> toUri()
            is AnyTLSBean -> toUri()
            is TrustTunnelBean -> toUri()

            is ShadowQUICBean -> if (subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
                toUri()
            } else {
                toUniversalLink()
            }

            else -> toUniversalLink()
        }
    }

    fun mustUsePlugin(): Boolean = when (type) {
        TYPE_MIERU -> true
        TYPE_JUICITY -> true
        TYPE_SHADOWQUIC -> true
        TYPE_CUSTOM_PLUGIN -> true
        else -> false
    }

    private val exportName get() = "${requireBean().displayName()}.json"

    suspend fun exportConfig(): Pair<String, String> {
        return with(requireBean()) {
            StringBuilder().apply {
                val config = buildConfig(this@ProxyEntity, forExport = true)
                append(config.configJson)

                if (!config.metadata.externalIndex.all { it.chain.isEmpty() }) {
                    name = "profiles.txt"
                }

                val logLevel = DataStore.logLevel.get()
                for ((chain) in config.metadata.externalIndex) {
                    chain.entries.forEach { [port, profile] ->
                        when (val bean = profile.requireBean()) {
                            is MieruBean -> {
                                append("\n\n")
                                append(bean.buildMieruConfig(port, logLevel))
                            }

                            is NaiveBean -> {
                                append("\n\n")
                                append(bean.buildNaiveConfig(port))
                            }

                            is HysteriaBean -> {
                                append("\n\n")
                                append(bean.buildHysteriaConfig(port, false, null))
                            }

                            is JuicityBean -> {
                                append("\n\n")
                                append(bean.buildJuicityConfig(port, false))
                            }

                            is ShadowQUICBean -> {
                                append("\n\n")
                                append(bean.buildShadowQUICConfig(port, false, logLevel))
                            }

                            is CustomPluginBean -> {
                                val repository = resolveRepository()
                                val caInfo = readPluginCaInfo(repository.externalAssetsDir)
                                val cacheDir = repository.cacheDir.invariantPathString()
                                val shouldProtect = port in config.metadata.protectedPluginPorts
                                val renderedConfig = bean.buildCustomPluginConfig(
                                    port = port,
                                    shouldProtect = shouldProtect,
                                    logLevel = logLevel,
                                    caPath = caInfo.path,
                                    caContent = caInfo.content,
                                    cacheDir = cacheDir,
                                )
                                val configName = bean.sanitizedConfigFileName(port)
                                val context = CustomPluginRenderContext(
                                    port = port,
                                    shouldProtect = shouldProtect,
                                    logLevel = logLevel,
                                    protectPath = if (shouldProtect) protectPath else "",
                                    caPath = caInfo.path,
                                    caContent = caInfo.content,
                                    cacheDir = cacheDir,
                                    configFileToken = if (renderedConfig.isNotBlank()) configName else "",
                                )
                                val target = if (PlatformInfo.isAndroid) {
                                    bean.pluginId.blankAsNull() ?: bean.executablePath.blankAsNull()
                                } else {
                                    bean.executablePath.blankAsNull() ?: bean.pluginId.blankAsNull()
                                }
                                val commandLine = (listOfNotNull(target) + bean.renderCommandArgs(context))
                                    .joinToString(" ")
                                val env = bean.renderEnvironment(context)
                                if (commandLine.isNotBlank() || env.isNotEmpty() || renderedConfig.isNotBlank()) {
                                    append("\n\n")
                                    if (commandLine.isNotBlank()) {
                                        append(commandLine)
                                    }
                                    if (env.isNotEmpty()) {
                                        if (commandLine.isNotBlank()) append("\n")
                                        for ((key, value) in env) {
                                            append("$key=$value\n")
                                        }
                                    }
                                    if (renderedConfig.isNotBlank()) {
                                        if (commandLine.isNotBlank() || env.isNotEmpty()) append("\n")
                                        append(renderedConfig)
                                    }
                                }
                            }
                        }
                    }
                }
            }.toString()
        } to exportName
    }

    suspend fun exportOutbound(): Pair<String, String> = buildSingBoxOutbound(requireBean()) to exportName

    suspend fun needExternal(): Boolean {
        return when (type) {
            TYPE_MIERU -> true
            TYPE_SHADOWQUIC -> true
            TYPE_CUSTOM_PLUGIN -> true

            TYPE_HYSTERIA -> !hysteriaBean!!.canUseSingBox()

            TYPE_JUICITY -> {
                // https://github.com/juicity/juicity/issues/140
                !DataStore.enableFakeDns.get() &&
                    DataStore.providerJuicity.get() != ProtocolProvider.CORE
            }

            TYPE_NAIVE -> {
                val bean = naiveBean!!
                if (bean.enableEch) {
                    return false
                }
                if (bean.noPostQuantum) {
                    return true
                }
                if (bean.tunnelTimeout > 0 || bean.idleTimeout > 0) {
                    return true
                }
                DataStore.providerNaive.get() == ProtocolProvider.PLUGIN
            }

            else -> false
        }
    }

    fun putBean(bean: AbstractBean): ProxyEntity {
        socksBean = null
        httpBean = null
        ssBean = null
        vmessBean = null
        vlessBean = null
        trojanBean = null
        mieruBean = null
        naiveBean = null
        hysteriaBean = null
        sshBean = null
        wgBean = null
        openConnectBean = null
        openVPNBean = null
        ikev2Bean = null
        sstpBean = null
        masqueBean = null
        tailscaleBean = null
        tailcatBean = null
        tuicBean = null
        juicityBean = null
        directBean = null
        shadowTLSBean = null
        anyTLSBean = null
        shadowQUICBean = null
        trustTunnelBean = null
        snellBean = null
        proxySetBean = null
        chainBean = null
        configBean = null
        customPluginBean = null

        when (bean) {
            is SOCKSBean -> {
                type = TYPE_SOCKS
                socksBean = bean
            }

            is HttpBean -> {
                type = TYPE_HTTP
                httpBean = bean
            }

            is ShadowsocksBean -> {
                type = TYPE_SS
                ssBean = bean
            }

            is SnellBean -> {
                type = TYPE_SNELL
                snellBean = bean
            }

            is VMessBean -> {
                type = TYPE_VMESS
                vmessBean = bean
            }

            is VLESSBean -> {
                type = TYPE_VLESS
                vlessBean = bean
            }

            is TrojanBean -> {
                type = TYPE_TROJAN
                trojanBean = bean
            }

            is MieruBean -> {
                type = TYPE_MIERU
                mieruBean = bean
            }

            is NaiveBean -> {
                type = TYPE_NAIVE
                naiveBean = bean
            }

            is HysteriaBean -> {
                type = TYPE_HYSTERIA
                hysteriaBean = bean
            }

            is SSHBean -> {
                type = TYPE_SSH
                sshBean = bean
            }

            is WireGuardBean -> {
                type = TYPE_WG
                wgBean = bean
            }

            is OpenConnectBean -> {
                type = TYPE_OPENCONNECT
                openConnectBean = bean
            }

            is OpenVPNBean -> {
                type = TYPE_OPENVPN
                openVPNBean = bean
            }

            is IKEv2Bean -> {
                type = TYPE_IKEV2
                ikev2Bean = bean
            }

            is SSTPBean -> {
                type = TYPE_SSTP
                sstpBean = bean
            }

            is MASQUEBean -> {
                type = TYPE_MASQUE
                masqueBean = bean
            }

            is NetBirdBean -> {
                type = TYPE_NETBIRD
                netBirdBean = bean
            }

            is TailscaleBean -> {
                type = TYPE_TAILSCALE
                tailscaleBean = bean
            }

            is TailcatBean -> {
                type = TYPE_TAILCAT
                tailcatBean = bean
            }

            is TuicBean -> {
                type = TYPE_TUIC
                tuicBean = bean
            }

            is JuicityBean -> {
                type = TYPE_JUICITY
                juicityBean = bean
            }

            is DirectBean -> {
                type = TYPE_DIRECT
                directBean = bean
            }

            is ShadowTLSBean -> {
                type = TYPE_SHADOWTLS
                shadowTLSBean = bean
            }

            is AnyTLSBean -> {
                type = TYPE_ANYTLS
                anyTLSBean = bean
            }

            is ShadowQUICBean -> {
                type = TYPE_SHADOWQUIC
                shadowQUICBean = bean
            }

            is TrustTunnelBean -> {
                type = TYPE_TRUST_TUNNEL
                trustTunnelBean = bean
            }

            is ProxySetBean -> {
                type = TYPE_PROXY_SET
                proxySetBean = bean
            }

            is ChainBean -> {
                type = TYPE_CHAIN
                chainBean = bean
            }

            is ConfigBean -> {
                type = TYPE_CONFIG
                configBean = bean
            }

            is CustomPluginBean -> {
                type = TYPE_CUSTOM_PLUGIN
                customPluginBean = bean
            }

            else -> error("Undefined type $type")
        }
        return this
    }

    @RoomDao
    interface Dao {

        @Query("select * from proxy_entities")
        suspend fun getAll(): List<ProxyEntity>

        @Query("SELECT id FROM proxy_entities WHERE groupId = :groupId ORDER BY userOrder, id")
        suspend fun getIdsByGroup(groupId: Long): List<Long>

        @Query("SELECT * FROM proxy_entities WHERE groupId = :groupId ORDER BY userOrder, id")
        fun getByGroup(groupId: Long): Flow<List<ProxyEntity>>

        @Query("SELECT * FROM proxy_entities WHERE id in (:proxyIds)")
        suspend fun getEntities(proxyIds: List<Long>): List<ProxyEntity>

        @Query("SELECT * FROM proxy_entities WHERE type = :type ORDER BY groupId, userOrder, id")
        suspend fun getByType(type: Int): List<ProxyEntity>

        @Query("SELECT COUNT(*) FROM proxy_entities WHERE groupId = :groupId")
        fun countByGroup(groupId: Long): Flow<Long>

        @Query("SELECT  MAX(userOrder) + 1 FROM proxy_entities WHERE groupId = :groupId")
        suspend fun nextOrder(groupId: Long): Long?

        @Query("SELECT * FROM proxy_entities WHERE id = :proxyId")
        suspend fun getById(proxyId: Long): ProxyEntity?

        @Query("DELETE FROM proxy_entities WHERE id IN (:proxyId)")
        suspend fun deleteById(proxyId: Long): Int

        @Query("DELETE FROM proxy_entities WHERE groupId = :groupId")
        suspend fun deleteByGroup(groupId: Long)

        @Query("DELETE FROM proxy_entities WHERE groupId in (:groupId)")
        suspend fun deleteByGroup(groupId: LongArray)

        @Delete
        suspend fun deleteProxy(proxy: ProxyEntity): Int

        @Delete
        suspend fun deleteProxy(proxies: List<ProxyEntity>): Int

        @Query("DELETE FROM proxy_entities WHERE id IN (:proxyIds)")
        suspend fun deleteProxies(proxyIds: List<Long>): Int

        @Update
        suspend fun updateProxy(proxy: ProxyEntity): Int

        @Update
        suspend fun updateProxy(proxies: List<ProxyEntity>): Int

        @Insert
        suspend fun addProxy(proxy: ProxyEntity): Long

        @Insert
        suspend fun insert(proxies: List<ProxyEntity>)

        @Query("DELETE FROM proxy_entities WHERE groupId = :groupId")
        suspend fun deleteAll(groupId: Long): Int

        @Query("DELETE FROM proxy_entities")
        suspend fun reset()

        /**
         * Though UI disallow edit config when it is running,
         * but like chain members still can be edited when running.
         * This can just update the traffic of a proxy entity when not influence other settings.
         */
        @Query(
            """
        UPDATE proxy_entities
           SET tx = CASE WHEN :tx  IS NULL THEN tx  ELSE :tx  END,
               rx = CASE WHEN :rx  IS NULL THEN rx  ELSE :rx  END
         WHERE id = :id
    """,
        )
        suspend fun updateTraffic(id: Long, tx: Long?, rx: Long?): Int

        @Transaction
        suspend fun syncProxies(
            toInsert: List<ProxyEntity>,
            toUpdate: List<ProxyEntity>,
            toDelete: List<ProxyEntity>,
        ) {
            if (toInsert.isNotEmpty()) {
                insert(toInsert)
            }
            if (toUpdate.isNotEmpty()) {
                val _ = updateProxy(toUpdate)
            }
            if (toDelete.isNotEmpty()) {
                val _ = deleteProxy(toDelete)
            }
        }
    }

    override fun describeContents(): Int {
        return 0
    }
}
