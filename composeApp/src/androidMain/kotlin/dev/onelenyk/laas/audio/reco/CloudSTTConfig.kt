package dev.onelenyk.laas.audio.reco

enum class TransportType { WEBSOCKET, HTTP }

data class CloudSTTConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8000,
    val useHttps: Boolean = false,
    val transport: TransportType = TransportType.WEBSOCKET,
    val language: String = "uk",
    val connectionTimeoutMs: Long = 5000,
    val enableAutoReconnect: Boolean = false
) {
    val baseUrl: String get() = "${if (useHttps) "https" else "http"}://$host:$port"
    val wsEndpoint: String get() = "${if (useHttps) "wss" else "ws"}://$host:$port/ws/stt"
    val httpEndpoint: String get() = "$baseUrl/stt"
}
