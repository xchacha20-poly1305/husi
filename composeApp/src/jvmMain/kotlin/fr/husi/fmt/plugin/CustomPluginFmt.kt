package fr.husi.fmt.plugin

import fr.husi.PLUGIN_CA_FILE
import fr.husi.ktx.invariantPathString
import fr.husi.ktx.readText
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.resolve

const val PLACEHOLDER_LISTEN_HOST = "{{listen_host}}"
const val PLACEHOLDER_LISTEN_PORT = "{{listen_port}}"
const val PLACEHOLDER_LISTEN_ADDR = "{{listen_addr}}"
const val PLACEHOLDER_FINAL_HOST = "{{final_host}}"
const val PLACEHOLDER_FINAL_PORT = "{{final_port}}"
const val PLACEHOLDER_FINAL_ADDR = "{{final_addr}}"
const val PLACEHOLDER_SERVER_HOST = "{{server_host}}"
const val PLACEHOLDER_SERVER_PORT = "{{server_port}}"
const val PLACEHOLDER_CONFIG = "{{config}}"
const val PLACEHOLDER_PROTECT_PATH = "{{protect_path}}"
const val PLACEHOLDER_CA_PATH = "{{ca_path}}"
const val PLACEHOLDER_CA_CONTENT = "{{ca_content}}"
const val PLACEHOLDER_CA_CONTENT_JSON = "{{ca_content_json}}"
const val PLACEHOLDER_LOG_LEVEL = "{{log_level}}"
const val PLACEHOLDER_CACHE_DIR = "{{cache_dir}}"

data class PluginCaInfo(
    val path: String,
    val content: String,
)

fun readPluginCaInfo(externalAssetsDir: PlatformFile): PluginCaInfo {
    val file = externalAssetsDir.resolve(PLUGIN_CA_FILE).takeIf { it.isRegularFile() }
        ?: return PluginCaInfo(path = "", content = "")
    return PluginCaInfo(
        path = file.invariantPathString(),
        content = file.readText(),
    )
}

fun CustomPluginBean.sanitizedConfigFileName(): String {
    val cleaned = buildString(configFileName.length) {
        for (char in configFileName.trim()) {
            if (char != '/' && char != '\\' && char != '\u0000' && char != ':') {
                append(char)
            }
        }
    }
    if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
        return "custom.json"
    }
    return "custom_$cleaned"
}

private enum class ArgTokenizerState {
    NORMAL,
    SINGLE_QUOTED,
    DOUBLE_QUOTED,
}

fun parseCommandArgs(raw: String): List<String> {
    if (raw.isEmpty()) return emptyList()
    val result = ArrayList<String>()
    val current = StringBuilder()
    var state = ArgTokenizerState.NORMAL
    var hasToken = false
    var i = 0
    while (i < raw.length) {
        val char = raw[i]
        when (state) {
            ArgTokenizerState.NORMAL -> when {
                char == '\'' -> {
                    state = ArgTokenizerState.SINGLE_QUOTED
                    hasToken = true
                }

                char == '"' -> {
                    state = ArgTokenizerState.DOUBLE_QUOTED
                    hasToken = true
                }

                char == '\\' -> {
                    if (i + 1 < raw.length) {
                        i++
                        current.append(raw[i])
                    } else {
                        current.append('\\')
                    }
                    hasToken = true
                }

                char.isWhitespace() -> {
                    if (hasToken) {
                        result.add(current.toString())
                        current.setLength(0)
                        hasToken = false
                    }
                }

                else -> {
                    current.append(char)
                    hasToken = true
                }
            }

            ArgTokenizerState.SINGLE_QUOTED -> {
                if (char == '\'') {
                    state = ArgTokenizerState.NORMAL
                } else {
                    current.append(char)
                }
            }

            ArgTokenizerState.DOUBLE_QUOTED -> when (char) {
                '"' -> state = ArgTokenizerState.NORMAL
                '\\' -> {
                    if (i + 1 < raw.length && (raw[i + 1] == '"' || raw[i + 1] == '\\')) {
                        i++
                        current.append(raw[i])
                    } else {
                        current.append('\\')
                    }
                }

                else -> current.append(char)
            }
        }
        i++
    }
    if (hasToken) {
        result.add(current.toString())
    }
    return result
}

fun parseEnvironment(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    for (line in raw.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith('#')) {
            continue
        }
        val equalIndex = trimmed.indexOf('=')
        if (equalIndex <= 0) continue
        val key = trimmed.substring(0, equalIndex).trim()
        if (key.isEmpty()) continue
        val value = trimmed.substring(equalIndex + 1)
        result[key] = value
    }
    return result
}
