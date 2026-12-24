package smarthome.server.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import smarthome.infrastructure.adapter.virtual.VirtualDeviceAdapter
import smarthome.server.service.DeviceAdapterRegistry

/** Задаёт виртуальный адаптер по умолчанию для всех устройств при запуске сервера. */
@Configuration(proxyBeanMethods = false)
class AdapterConfiguration {
    @Bean
    fun deviceAdapters() = DeviceAdapterRegistry(VirtualDeviceAdapter())
}
