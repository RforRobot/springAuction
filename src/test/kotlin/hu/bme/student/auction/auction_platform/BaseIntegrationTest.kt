package hu.bme.student.auction.auction_platform

import hu.bme.student.auction.auction_platform.user.AuthResponse
import hu.bme.student.auction.auction_platform.user.LoginRequest
import org.junit.jupiter.api.BeforeEach
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.client.expectBody

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
abstract class BaseIntegrationTest {

    @LocalServerPort
    protected var port: Int = 0

    protected lateinit var client: RestTestClient

    @BeforeEach
    fun setUpClient() {
        client = RestTestClient.bindToServer()
            .baseUrl("http://localhost:$port")
            .build()
    }

    protected fun login(email: String, password: String = "Password123!"): AuthResponse {
        return client.post()
            .uri("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .body(LoginRequest(email = email, password = password))
            .exchange()
            .expectStatus().isOk
            .expectBody<AuthResponse>()
            .returnResult()
            .responseBody!!
    }
}