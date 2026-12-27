package fr.husi.bg

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.fmt.hysteria.buildHysteriaConfig
import fr.husi.fmt.juicity.JuicityBean
import fr.husi.fmt.juicity.buildJuicityConfig
import fr.husi.fmt.mieru.MieruBean
import fr.husi.fmt.mieru.buildMieruConfig
import fr.husi.fmt.naive.NaiveBean
import fr.husi.fmt.naive.buildNaiveConfig
import fr.husi.fmt.plugin.CustomPluginBean
import fr.husi.fmt.plugin.parseCommandArgs
import fr.husi.fmt.plugin.parseEnvironment
import fr.husi.fmt.plugin.readPluginCaInfo
import fr.husi.fmt.plugin.sanitizedConfigFileName
import fr.husi.fmt.pluginEntry
import fr.husi.fmt.protectPath
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowquic.buildShadowQUICConfig
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_PluginOptions
import fr.husi.fmt.singbox.SingBoxOptions.UDPOverTCPOptions
import fr.husi.fmt.singbox.listableOf
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.invariantPathString
import fr.husi.logLevelString
import fr.husi.platform.PlatformInfo
import fr.husi.plugin.PluginManager
import fr.husi.proto.v1.PluginRuntime
import fr.husi.repository.resolveRepository

fun resolvePluginExecutable(bean: AbstractBean): String = when (bean) {
    is CustomPluginBean -> PluginManager.resolveCustomPluginExecutable(
        pluginId = bean.pluginId,
        executablePath = bean.executablePath,
    )

    else -> PluginManager.init(bean.pluginEntry().pluginId)!!.path
}

internal fun buildPluginOutbound(
    bean: AbstractBean,
    tag: String,
    direct: Boolean,
    protect: Boolean,
    logLevel: Int,
    forExport: Boolean,
): Outbound_PluginOptions {
    val id = if (bean is CustomPluginBean) {
        bean.pluginId.ifBlank { "custom-plugin" }
    } else {
        bean.pluginEntry().pluginId
    }
    val executable = if (forExport) {
        id
    } else {
        resolvePluginExecutable(bean)
    }
    val attachments = linkedMapOf<String, String>()
    fun file(name: String, content: String): String {
        attachments[name] = content
        return $$"${file:$$name}"
    }

    return Outbound_PluginOptions().apply {
        type = SingBoxConstants.TYPE_PLUGIN
        this.tag = tag
        name = id
        server = bean.serverAddress.takeIf { it.isNotBlank() }
        server_port = bean.serverPort.takeIf { it > 0 }
        if (direct) this.direct = true
        if (protect) this.protect = true
        if (bean.needUDPOverTCP) {
            udp_over_tcp = UDPOverTCPOptions().apply {
                enabled = true
            }
        }
        when (bean) {
            is MieruBean -> {
                config_name = "mieru.json"
                config = bean.buildMieruConfig(logLevel)
                environment = linkedMapOf("MIERU_CONFIG_JSON_FILE" to "{{config}}").apply {
                    if (protect) put("MIERU_PROTECT_PATH", "{{protect_path}}")
                }
                command = listableOf(executable, "run")
            }

            is NaiveBean -> {
                config_name = "naive.json"
                config = bean.buildNaiveConfig()
                command = listableOf(executable, "{{config}}")
            }

            is HysteriaBean -> {
                config_name = "hysteria.json"
                config = bean.buildHysteriaConfig(protect, ::file)
                environment = linkedMapOf("HYSTERIA_DISABLE_UPDATE_CHECK" to "1")
                val legacy = bean.protocolVersion == HysteriaBean.PROTOCOL_VERSION_1
                command = buildList {
                    if (PlatformInfo.isAndroid && !legacy && bean.protocol == HysteriaBean.PROTOCOL_FAKETCP) {
                        addAll(listOf("su", "-c"))
                    }
                    add(executable)
                    add("client")
                    if (legacy) add("--no-check")
                    addAll(listOf("--config", "{{config}}", "--log-level"))
                    add(
                        if (legacy) {
                            if (logLevel > 0) "trace" else "warn"
                        } else {
                            if (logLevel > 0) "warn" else "error"
                        },
                    )
                }.toListable()
            }

            is JuicityBean -> {
                config_name = "juicity.json"
                config = bean.buildJuicityConfig(protect)
                environment = linkedMapOf("QUIC_GO_DISABLE_GSO" to "1")
                command = listableOf(executable, "run", "-c", "{{config}}")
            }

            is ShadowQUICBean -> {
                config_name = "shadowquic.yaml"
                config = bean.buildShadowQUICConfig(protect, logLevel, ::file)
                command = listableOf(executable, "-c", "{{config}}")
            }

            is CustomPluginBean -> {
                config = bean.config.takeIf { it.isNotBlank() }
                config_name = config?.let { bean.sanitizedConfigFileName() }
                command = buildList {
                    add(executable)
                    addAll(parseCommandArgs(bean.commandArgs))
                }.toListable()
                environment = parseEnvironment(bean.environment).takeIf { it.isNotEmpty() }?.toMutableMap()
            }

            else -> error("Unsupported external plugin $id")
        }
        if (attachments.isNotEmpty()) {
            files = attachments
        }
    }
}

internal fun pluginRuntime(hasPlugins: Boolean, logLevel: Int): PluginRuntime? {
    if (!hasPlugins) return null
    val repository = resolveRepository()
    val ca = readPluginCaInfo(repository.externalAssetsDir)
    return PluginRuntime(
        log_level = logLevelString(logLevel),
        cache_dir = repository.cacheDir.invariantPathString(),
        protect_path = protectPath,
        ca_path = ca.path,
        ca_content = ca.content,
    )
}
