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

    private fun send(path: String = "", key: String? = null, body: String? = null): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create(base + path))
        if (key != null) request.header("Idempotency-Key", key)
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body))
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun body(room: Int, end: String = "11:00") =
        """{"roomId":$room,"email":"user@example.com","startsAt":"2027-01-15T10:00:00+03:00","endsAt":"2027-01-15T$end:00+03:00"}"""

    private fun HttpResponse<String>.problem(status: Int, code: String) {
        assertEquals(status, statusCode(), body())
        assertTrue(headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"))
        assertTrue(body().contains("/problems/$code"), body())
    }

    @Test
    fun concurrentRequestsHaveOneWinner() {
        val start = CyclicBarrier(2)
        val responses = Executors.newFixedThreadPool(2).use { pool ->
            listOf("first", "second").map { key ->
                pool.submit<HttpResponse<String>> {
                    start.await(5, TimeUnit.SECONDS)
                    send(key = key, body = body(1))
                }
            }.map { it.get(20, TimeUnit.SECONDS) }
        }
        assertEquals(listOf(201, 409), responses.map { it.statusCode() }.sorted())
        responses.single { it.statusCode() == 409 }.problem(409, "slot-taken")
    }

    @Test
    fun cancellationReleasesOnlyTheExactSlot() {
        val created = send(key = "create", body = body(2))
        assertEquals(201, created.statusCode(), created.body())
        val path = created.headers().firstValue("Location").get().removePrefix("/bookings")
        assertEquals(created.body(), send(path).body())
        assertEquals(created.body(), send(key = "create", body = body(2)).body())
        send(key = "create", body = body(2, "12:00")).problem(400, "idempotency-key-reused")
        assertEquals(201, send(key = "overlap", body = body(2, "12:00")).statusCode())
        assertEquals(200, send("$path/cancellations", body = "").statusCode())
        send("$path/cancellations", body = "").problem(409, "booking-already-cancelled")
        assertTrue(send(path).body().contains("CANCELLED"))
        assertEquals(created.body(), send(key = "create", body = body(2)).body())
        assertEquals(201, send(key = "replacement", body = body(2)).statusCode())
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
        assertEquals(201, send(key = "third", body = body(3)).statusCode())
    }
}
