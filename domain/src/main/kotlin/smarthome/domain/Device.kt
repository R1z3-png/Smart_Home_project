package smarthome.domain

sealed interface Device {
    val id: String
    val name: String
    val roomId: String
    val on: Boolean
}
