package smarthome.domain.device

/** Реле поддерживает только включение и выключение. */
data class Relay(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
) : Device
