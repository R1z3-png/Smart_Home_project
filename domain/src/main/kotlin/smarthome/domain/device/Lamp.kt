package smarthome.domain.device

/** Лампа с яркостью от 0 до 100. Уровень яркости сохраняется при выключении. */
data class Lamp(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
    val brightness: Int = 100,
) : Device {
    init {
        require(brightness in 0..100) { "Brightness must be between 0 and 100" }
    }

    /** Возвращает копию лампы с заданным питанием. */
    fun setPower(on: Boolean): Lamp = copy(on = on)
}
