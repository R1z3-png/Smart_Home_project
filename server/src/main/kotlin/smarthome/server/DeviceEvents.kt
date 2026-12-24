package smarthome.server

import jakarta.annotation.PreDestroy
import org.springframework.http.MediaType
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import smarthome.domain.device.Device
import smarthome.domain.repository.DeviceRepository
import smarthome.server.dto.response
import smarthome.server.service.DeviceChanges
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Ведёт SSE-подписки, чтобы клиент получал изменения устройств без периодических запросов. */
@Component
class DeviceEvents(
    private val devices: DeviceRepository,
    private val properties: HomeProperties,
) : DeviceChanges {
    private class Subscriber(
        val ip: String,
        val emitter: SseEmitter,
    ) {
        val executor = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, ArrayBlockingQueue(128))
    }

    private val subscribers = mutableSetOf<Subscriber>()

    /** Проверяет лимиты соединений и отправляет новому подписчику начальный снимок устройств. */
    @Synchronized
    fun subscribe(ip: String): SseEmitter {
        if (subscribers.size >= properties.eventConnections || subscribers.count { it.ip == ip } >= properties.eventConnectionsPerIp) {
            throw EventConnectionsExceeded()
        }
        val subscriber = Subscriber(ip, SseEmitter(0L))
        val rooms = devices.roomNames()
        val snapshot = devices.list().map { it.response(rooms.getValue(it.roomId)) }
        subscribers.add(subscriber)
        subscriber.emitter.onCompletion { remove(subscriber) }
        subscriber.emitter.onTimeout { remove(subscriber) }
        subscriber.emitter.onError { remove(subscriber) }
        send(subscriber, "snapshot", snapshot)
        return subscriber.emitter
    }

    /** Синхронизирует запись со снимком при подписке и рассылает событие только после успешной записи. */
    @Synchronized
    override fun change(action: () -> Device): Device {
        val device = action()
        val response = device.response(devices.roomNames().getValue(device.roomId))
        subscribers.toList().forEach { send(it, "device-updated", response) }
        return device
    }

    /** Поддерживает открытые соединения, пока состояние устройств не меняется. */
    @Scheduled(fixedDelay = 15000)
    @Synchronized
    fun heartbeat() {
        subscribers.toList().forEach { send(it, "heartbeat", "keep-alive") }
    }

    /** При остановке сервера завершает подписки и освобождает их ресурсы. */
    @PreDestroy
    @Synchronized
    fun close() {
        subscribers.toList().forEach {
            remove(it)
            it.emitter.complete()
        }
    }

    /** Ставит событие в очередь конкретного клиента, чтобы медленный получатель не задерживал остальных. */
    private fun send(
        subscriber: Subscriber,
        name: String,
        data: Any,
    ) {
        try {
            subscriber.executor.execute {
                try {
                    subscriber.emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON))
                } catch (_: Exception) {
                    remove(subscriber)
                    subscriber.emitter.complete()
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            remove(subscriber)
            subscriber.emitter.complete()
        }
    }

    /** Отключает подписчика и останавливает обработку его очереди. */
    @Synchronized
    private fun remove(subscriber: Subscriber) {
        if (subscribers.remove(subscriber)) subscriber.executor.shutdownNow()
    }
}
