package labs

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** Lab 0 smoke endpoint: one cheap query, so k6 traffic shows up in the base panels. */
@RestController
class PingController(private val jdbc: JdbcTemplate) {
    @GetMapping("/ping")
    fun ping(): Map<String, Any?> = mapOf("ok" to jdbc.queryForObject("SELECT 1", Int::class.java))
}
