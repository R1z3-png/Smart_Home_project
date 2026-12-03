package smarthome.domain

sealed interface VirtualDevice {
    val id: String
    val name: String
    val roomId: String
    val on: Boolean
}
