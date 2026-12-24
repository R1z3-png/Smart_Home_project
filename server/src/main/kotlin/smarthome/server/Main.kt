package smarthome.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

/** Spring ищет компоненты в этом пакете и его подпакетах. Здесь же включены фоновые задачи. */
@EnableScheduling
@EnableConfigurationProperties(HomeProperties::class)
@SpringBootApplication(proxyBeanMethods = false)
class SmartHomeServer

/** Запускает Spring Boot со встроенным HTTP-сервером. */
fun main(args: Array<String>) {
    runApplication<SmartHomeServer>(*args)
}
