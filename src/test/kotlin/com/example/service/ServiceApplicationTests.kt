package com.example.service

import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.web.servlet.client.RestTestClient

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ServiceApplicationTests(@LocalServerPort port: Int) {
    private val client = RestTestClient.bindToServer().baseUrl("http://localhost:$port").build()

    @Test
    fun healthCheck() {
        client.get().uri("/actuator/health").accept(MediaType.APPLICATION_JSON).exchange()
            .expectStatus().isOk
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
            .expectBody().jsonPath("$.status").isEqualTo("UP")
    }

    @Test
    fun environmentIsNotExposed() {
        client.get().uri("/actuator/env").exchange()
            .expectStatus().isNotFound
    }

    @Test
    fun unknownRouteReturnsNotFound() {
        client.get().uri("/missing-route").accept(MediaType.APPLICATION_JSON).exchange()
            .expectStatus().isNotFound
    }
}
