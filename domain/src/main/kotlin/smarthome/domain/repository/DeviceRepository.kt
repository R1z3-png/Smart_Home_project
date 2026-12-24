package smarthome.domain.repository

import smarthome.domain.device.Device

/** Доступ к устройствам и названиям комнат без привязки к формату хранения. */
interface DeviceRepository {
    /** Сопоставляет идентификаторы комнат с названиями. */
    fun roomNames(): Map<String, String>

    /** Возвращает устройства с текущими состояниями. */
    fun list(): List<Device>

    /** Выполняет локальное преобразование в транзакции записи. Внешние вызовы внутри transform запрещены. */
    fun updateState(
        id: String,
        transform: (Device) -> Device,
    ): Device?
}
