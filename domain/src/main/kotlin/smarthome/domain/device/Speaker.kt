package smarthome.domain.device

/** Состояния воспроизведения колонки. */
enum class Playback { STOPPED, PLAYING, PAUSED }

/** Колонка с громкостью от 0 до 100. При отключённом питании допустимо только состояние STOPPED. */
data class Speaker(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
    val volume: Int = 0,
    val playback: Playback = Playback.STOPPED,
) : Device {
    init {
        require(on || playback == Playback.STOPPED) { "A powered-off speaker must be stopped" }
        require(volume in 0..100) { "Volume must be between 0 and 100" }
    }
}
