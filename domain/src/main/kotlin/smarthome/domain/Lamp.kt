package smarthome.domain

data class Lamp(
    val id: String,
    val name: String,
    val roomId: String,
    val on: Boolean = false,
) {
    fun setPower(on: Boolean): Lamp = copy(on = on)
}
