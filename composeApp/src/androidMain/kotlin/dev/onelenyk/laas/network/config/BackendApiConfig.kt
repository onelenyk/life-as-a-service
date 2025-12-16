package dev.onelenyk.laas.network.config

data class BackendApiConfig(
    val host: String = "192.168.1.100",
    val port: Int = 8000,
    val useHttps: Boolean = false,
    val connectTimeoutMs: Long = 10000L,
    val requestTimeoutMs: Long = 30000L,
    val socketTimeoutMs: Long = 30000L
) {
    val baseUrl: String get() = "${if (useHttps) "https" else "http"}://$host:$port"
}
