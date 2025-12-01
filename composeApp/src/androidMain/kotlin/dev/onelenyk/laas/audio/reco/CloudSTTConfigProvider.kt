package dev.onelenyk.laas.audio.reco

object CloudSTTConfigProvider {
    private var _config: CloudSTTConfig = CloudSTTConfig()
    val config: CloudSTTConfig get() = _config

    fun updateConfig(newConfig: CloudSTTConfig) {
        _config = newConfig
    }
}
