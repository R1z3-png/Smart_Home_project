package smarthome.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@EnableScheduling
@EnableConfigurationProperties(HomeProperties::class)
@SpringBootApplication(proxyBeanMethods = false)
class SmartHomeServer

fun main(args: Array<String>) {
    runApplication<SmartHomeServer>(*args)
}
