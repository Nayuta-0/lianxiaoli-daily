package com.groupbrief.app.data.network

import java.net.URI

data class BridgeConfig(val baseUrl: String, val token: String) {
    companion object {
        fun fromUserInput(rawUrl: String, rawToken: String): BridgeConfig {
            val token = rawToken.trim()
            require(token.isNotBlank()) { "访问令牌不能为空" }
            val normalized = rawUrl.trim().trimEnd('/')
            val uri = runCatching { URI(normalized) }.getOrNull()
                ?: throw IllegalArgumentException("Bridge 地址格式不正确")
            require(uri.scheme == "http" || uri.scheme == "https") { "Bridge 地址只支持 HTTP 或 HTTPS" }
            val host = uri.host?.lowercase() ?: throw IllegalArgumentException("Bridge 地址缺少主机")
            require(isPrivateHost(host)) { "Bridge 只允许局域网或本机地址" }
            require(uri.port == -1 || uri.port in 1..65535) { "Bridge 端口不正确" }
            require(uri.path.isNullOrBlank() || uri.path == "/") { "Bridge 地址不能包含额外路径" }
            return BridgeConfig(normalized, token)
        }

        private fun isPrivateHost(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local")) return true
            val parts = host.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            return parts[0] == 10 || parts[0] == 127 ||
                (parts[0] == 192 && parts[1] == 168) ||
                (parts[0] == 172 && parts[1] in 16..31) ||
                (parts[0] == 169 && parts[1] == 254)
        }
    }
}
