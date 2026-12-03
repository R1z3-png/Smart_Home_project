package smarthome.domain

data class Lamp(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
    val brightness: Int = 100,
) : VirtualDevice {
    init {
        require(brightness in 0..100) { "Brightness must be between 0 and 100" }
    }

    fun setPower(on: Boolean): Lamp = copy(on = on)
}
