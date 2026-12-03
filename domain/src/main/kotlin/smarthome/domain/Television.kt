package smarthome.domain

data class Television(
    override val id: String,
    override val name: String,
    override val roomId: String,
    override val on: Boolean = false,
    val volume: Int = 0,
) : VirtualDevice {
    init {
        require(volume in 0..100) { "Volume must be between 0 and 100" }
    }
}
