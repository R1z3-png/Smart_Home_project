package smarthome.server

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest
import java.time.Duration

/** HTTP-фильтр проверяет доступ до вызова любого REST-контроллера. */
@Component
class ApiAccess(
    properties: HomeProperties,
    private val mapper: ObjectMapper,
) : OncePerRequestFilter() {
    private val secret = properties.token.toByteArray()
    private val recent = mutableMapOf<String, ArrayDeque<Long>>()
    private val eventRecent = mutableMapOf<String, ArrayDeque<Long>>()
    private val minute = Duration.ofMinutes(1).toNanos()
    private var lastCleanup = System.nanoTime()

    /** Считает запросы за последнюю минуту по IP отдельно для открытия SSE и обычных запросов. */
    @Synchronized
    private fun allow(
        ip: String,
        event: Boolean,
    ): Boolean {
        val now = System.nanoTime()
        if (now - lastCleanup >= minute) {
            recent.entries.removeIf { now - it.value.last() >= minute }
            eventRecent.entries.removeIf { now - it.value.last() >= minute }
            lastCleanup = now
        }
        val times = (if (event) eventRecent else recent).getOrPut(ip) { ArrayDeque() }
        while (times.isNotEmpty() && now - times.first() >= minute) times.removeFirst()
        if (times.size >= if (event) 30 else 60) return false
        times.addLast(now)
        return true
    }

    /** Возвращает 429 или 401 при отказе и передаёт дальше только разрешённые запросы. */
    override fun doFilterInternal(
        req: HttpServletRequest,
        res: HttpServletResponse,
        chain: FilterChain,
    ) {
        res.contentType = "application/json"
        val header = req.getHeader("Authorization").orEmpty()
        if (!allow(req.remoteAddr, req.method == "GET" && req.requestURI == "${req.contextPath}/devices/events")) {
            res.status = 429
            res.setHeader("Retry-After", "60")
            mapper.writeValue(res.writer, ApiError("RATE_LIMIT", "Too many requests"))
        } else if (!header.startsWith("Bearer ", ignoreCase = true) ||
            !MessageDigest.isEqual(secret, header.drop(7).toByteArray())
        ) {
            res.status = 401
            res.setHeader("WWW-Authenticate", "Bearer")
            mapper.writeValue(res.writer, ApiError("UNAUTHORIZED", "Invalid or missing access token"))
        } else {
            chain.doFilter(req, res)
        }
    }
}
