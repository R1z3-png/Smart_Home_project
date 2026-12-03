package smarthome.domain

enum class Playback { STOPPED, PLAYING, PAUSED }

data class Speaker(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
    val volume: Int = 0,
    val playback: Playback = Playback.STOPPED,
) : VirtualDevice {
    init {
        require(on || playback == Playback.STOPPED) { "A powered-off speaker must be stopped" }
        require(volume in 0..100) { "Volume must be between 0 and 100" }
    }
}
