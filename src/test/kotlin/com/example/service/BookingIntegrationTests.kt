package com.example.service

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import tools.jackson.databind.json.JsonMapper
import java.net.ServerSocket
import java.nio.file.Path
import java.time.Duration
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingIntegrationTests(@LocalServerPort port: Int) {
    companion object {
        private val schema = "booking_test_" + UUID.randomUUID().toString().replace("-", "")

        @JvmStatic
        @DynamicPropertySource
        fun database(properties: DynamicPropertyRegistry) {
            properties.add("spring.flyway.default-schema") { schema }
            properties.add("spring.datasource.hikari.connection-init-sql") { "SET search_path TO $schema" }
        }

        @JvmStatic
        @AfterAll
        fun cleanup(@Autowired jdbc: JdbcClient) {
            jdbc.sql("DROP SCHEMA $schema CASCADE").update()
        }
    }

    private val base = "http://127.0.0.1:$port/bookings"
    private val client = HttpClient.newHttpClient()
    private val json = JsonMapper()

    private fun send(path: String = "", key: String? = null, body: String? = null, url: String = base): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create(url + path)).timeout(Duration.ofSeconds(15))
        if (key != null) request.header("Idempotency-Key", key)
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body))
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun body(room: Int, end: String = "11:00", email: String = "user@example.com") =
        """{"roomId":$room,"email":"$email","startsAt":"2027-01-15T10:00:00+03:00","endsAt":"2027-01-15T$end:00+03:00"}"""

    private fun HttpResponse<String>.success(status: Int) = json.readTree(body()).also {
        assertEquals(status, statusCode(), body())
    }

    private fun activeIds(room: Int, url: String = base): List<Long> = buildList {
        var index = 0
        do {
            val page = send("?status=ACTIVE&page=$index&size=20", url = url).success(200)
            for (item in page.required("items")) {
                assertEquals("ACTIVE", item.required("status").asString())
                if (item.required("roomId").asInt() == room) add(item.required("id").asLong())
            }
            index++
        } while (page.required("hasNext").asBoolean())
    }

    private fun HttpResponse<String>.problem(status: Int, code: String) {
        assertEquals(status, statusCode(), body())
        assertTrue(headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"))
        assertTrue(body().contains("/problems/$code"), body())
    }

    @Test
    fun concurrentRequestsHaveOneWinner() {
        assertTrue(activeIds(1).isEmpty())
        val start = CyclicBarrier(2)
        val responses = Executors.newFixedThreadPool(2).use { pool ->
            listOf("first", "second").map { key ->
                pool.submit<HttpResponse<String>> {
                    start.await(5, TimeUnit.SECONDS)
                    send(key = key, body = body(1, email = "$key@example.com"))
                }
            }.map { it.get(20, TimeUnit.SECONDS) }
        }
        assertEquals(listOf(201, 409), responses.map { it.statusCode() }.sorted())
        responses.single { it.statusCode() == 409 }.problem(409, "slot-taken")
        val winner = responses.single { it.statusCode() == 201 }.success(201)
        val id = winner.required("id").asLong()
        val active = activeIds(1)
        assertEquals(listOf(id), active)
        println("Room 1: 201 id=$id, 409 slot-taken, active=$active")
    }

    @Test
    fun cancellationReleasesOnlyTheExactSlot() {
        assertTrue(activeIds(2).isEmpty())
        val created = send(key = "create", body = body(2))
        assertEquals(201, created.statusCode(), created.body())
        val path = created.headers().firstValue("Location").get().removePrefix("/bookings")
        val original = created.success(201)
        assertEquals("ACTIVE", original.required("status").asString())
        assertEquals("/" + original.required("id").asLong(), path)
        assertEquals(original, send(path).success(200))
        assertEquals(created.body(), send(key = "create", body = body(2)).body())
        send(key = "create", body = body(2, "12:00")).problem(400, "idempotency-key-reused")
        assertEquals(201, send(key = "overlap", body = body(2, "12:00")).statusCode())
        val cancelled = send("$path/cancellations", body = "").success(200)
        assertEquals("CANCELLED", cancelled.required("status").asString())
        assertEquals(original.required("id"), cancelled.required("id"))
        send("$path/cancellations", body = "").problem(409, "booking-already-cancelled")
        assertEquals(cancelled, send(path).success(200))
        assertEquals(created.body(), send(key = "create", body = body(2)).body())
        val replacement = send(key = "replacement", body = body(2)).success(201)
        assertTrue(replacement.required("id") != original.required("id"))
        assertEquals(cancelled, send(path).success(200))
        println("Room 2: $path 201/200/200/409/200 CANCELLED, replacement=" + replacement.required("id"))
        assertTrue(send("?status=CANCELLED&size=1").body().contains("CANCELLED"))
    }

    @Test
    fun unknownRoomAndInvalidRequests() {
        send(key = "unknown", body = body(999)).problem(404, "room-not-found")
        send(key = "bad", body = body(3, "09:00")).problem(400, "invalid-interval")
        send(key = "missing", body = "{}").problem(400, "missing-field")
        send(body = body(3)).problem(400, "missing-idempotency-key")
        send("/999999").problem(404, "booking-not-found")
        send("?page=-1").problem(400, "invalid-page")
    }

    @Test
    fun bookingSurvivesApplicationRestart() {
        val created = withServer { url ->
            assertTrue(activeIds(3, url).isEmpty())
            send(key = "third", body = body(3), url = url).success(201)
        }
        val id = created.required("id").asLong()
        assertEquals("ACTIVE", created.required("status").asString())
        val restored = withServer { url -> send("/$id", url = url).success(200) }
        assertEquals(created, restored)
        println("Room 3: 201 -> restart -> 200 $restored")
    }

    private fun <T> withServer(check: (String) -> T): T {
        val port = ServerSocket(0).use { it.localPort }
        val url = "http://127.0.0.1:$port/bookings"
        val process = ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-jar", System.getProperty("booking.jar"),
            "--server.address=127.0.0.1", "--server.port=$port",
            "--spring.flyway.default-schema=$schema",
            "--spring.datasource.hikari.connection-init-sql=SET search_path TO $schema"
        ).inheritIO().start()
        try {
            println("Booking server PID=" + process.pid())
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
            while (process.isAlive && System.nanoTime() < deadline) {
                val ready = try {
                    send(url = url).statusCode() == 200
                } catch (_: java.net.ConnectException) {
                    false
                }
                if (ready) return check(url)
                Thread.sleep(250)
            }
            error("Booking server failed to start on port $port")
        } finally {
            process.destroy()
            if (!process.waitFor(15, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        }
    }
}
