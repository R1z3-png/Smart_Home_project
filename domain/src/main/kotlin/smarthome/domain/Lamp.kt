package smarthome.domain

data class Lamp(
    val id: String,
    val name: String,
    val roomId: String,
    val on: Boolean = false,
    val brightness: Int = 100,
) {
    init {
        require(brightness in 0..100) { "Brightness must be between 0 and 100" }
    }

    fun setPower(on: Boolean): Lamp = copy(on = on)
}
