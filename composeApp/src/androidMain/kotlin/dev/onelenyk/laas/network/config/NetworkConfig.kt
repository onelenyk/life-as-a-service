package dev.onelenyk.laas.network.config

data class RetryConfig(
    val maxRetries: Int = 3,
    val initialDelayMs: Long = 1000L,
    val maxDelayMs: Long = 10000L,
    val backoffMultiplier: Float = 2.0f,
    val retryOnServerErrors: Boolean = true,
    val retryOnNetworkErrors: Boolean = true
)

data class TimeoutConfig(
    val connectTimeoutMs: Long = 10000L,
    val requestTimeoutMs: Long = 30000L,
    val socketTimeoutMs: Long = 30000L
)

data class NetworkConfig(
    val backendApiConfig: BackendApiConfig,
    val retryConfig: RetryConfig = RetryConfig(),
    val timeoutConfig: TimeoutConfig = TimeoutConfig(),
    val enableLogging: Boolean = true,
    val enableRequestResponseLogging: Boolean = true
)
