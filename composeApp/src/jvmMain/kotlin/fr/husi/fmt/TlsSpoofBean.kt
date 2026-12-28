package fr.husi.fmt

import fr.husi.fmt.singbox.SingBoxOptions.OutboundTLSOptions
import fr.husi.fmt.singbox.isTlsSpoofWrongTTLEffective
import fr.husi.ktx.blankAsNull

interface TlsSpoofBean {
    var tlsSpoof: String
    var tlsSpoofMethod: String
    var tlsSpoofTTL: Int
}

internal fun Int.spoofTTLOrNull(method: String): Int? = takeIf {
    it in 1..255 && isTlsSpoofWrongTTLEffective(method)
}

internal fun OutboundTLSOptions.applyTlsSpoof(bean: TlsSpoofBean) {
    bean.tlsSpoof.blankAsNull()?.let {
        spoof = it
        spoof_method = bean.tlsSpoofMethod.blankAsNull()
        spoof_ttl = bean.tlsSpoofTTL.spoofTTLOrNull(bean.tlsSpoofMethod)
    }
}

internal fun TlsSpoofBean.readTlsSpoof(tls: OutboundTLSOptions) {
    tlsSpoof = tls.spoof.orEmpty()
    tlsSpoofMethod = tls.spoof_method.orEmpty()
    tlsSpoofTTL = (tls.spoof_ttl ?: 0).coerceIn(0, 255)
}
