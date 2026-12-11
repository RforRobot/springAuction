package hu.bme.student.auction.auction_platform

import hu.bme.student.auction.auction_platform.auction.AuctionClosedBroadcastPayload
import hu.bme.student.auction.auction_platform.auction.AuctionResponse
import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionService
import hu.bme.student.auction.auction_platform.auction.AuctionStatus
import hu.bme.student.auction.auction_platform.auction.CreateAuctionRequest
import hu.bme.student.auction.auction_platform.bidding.PlaceBidRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.messaging.converter.JacksonJsonMessageConverter
import org.springframework.messaging.simp.stomp.StompFrameHandler
import org.springframework.messaging.simp.stomp.StompHeaders
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter
import org.springframework.test.web.servlet.client.expectBody
import org.springframework.web.socket.WebSocketHttpHeaders
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.messaging.WebSocketStompClient
import org.springframework.web.socket.sockjs.client.SockJsClient
import org.springframework.web.socket.sockjs.client.WebSocketTransport
import java.lang.reflect.Type
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class AuctionWebSocketIntegrationTest : BaseIntegrationTest() {

    @Autowired
    private lateinit var auctionService: AuctionService

    @Autowired
    private lateinit var auctionRepository: AuctionRepository

    @Test
    fun `authenticated STOMP subscriber receives status broadcast when auction closes`() {
        val sellerAuth = login("seller@example.com")
        val bobAuth = login("bob@example.com")

        val auction = client.post()
            .uri("/api/v1/auctions")
            .header("Authorization", "Bearer ${sellerAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                CreateAuctionRequest(
                    title = "WebSocket Broadcast Test Watch",
                    description = "Automatic mechanical watch",
                    startingPrice = BigDecimal("200.0000"),
                    reservePrice = BigDecimal("220.0000"),
                    endTime = Instant.now().plus(1, ChronoUnit.HOURS)
                )
            )
            .exchange()
            .expectStatus().isCreated
            .expectBody<AuctionResponse>()
            .returnResult()
            .responseBody!!

        client.post()
            .uri("/api/v1/auctions/${auction.id}/bids")
            .header("Authorization", "Bearer ${bobAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("250.0000")))
            .exchange()
            .expectStatus().isCreated

        val sockJsClient = SockJsClient(listOf(WebSocketTransport(StandardWebSocketClient())))
        val stompClient = WebSocketStompClient(sockJsClient).apply {
            messageConverter = JacksonJsonMessageConverter()
        }

        val connectHeaders = StompHeaders().apply {
            add("Authorization", "Bearer ${bobAuth.token}")
        }

        val receivedPayload = CompletableFuture<AuctionClosedBroadcastPayload>()
        val session = stompClient.connectAsync(
            "http://localhost:$port/ws",
            WebSocketHttpHeaders(),
            connectHeaders,
            object : StompSessionHandlerAdapter() {}
        ).get(5, TimeUnit.SECONDS)

        try {
            session.subscribe(
                "/topic/auctions/${auction.id}/status",
                object : StompFrameHandler {
                    override fun getPayloadType(headers: StompHeaders): Type =
                        AuctionClosedBroadcastPayload::class.java

                    override fun handleFrame(headers: StompHeaders, payload: Any?) {
                        receivedPayload.complete(payload as AuctionClosedBroadcastPayload)
                    }
                }
            )

            // Sleep so the SUBSCRIBE frame is processed before publishing
            Thread.sleep(200)

            val entity = auctionRepository.findById(auction.id).orElseThrow()
            entity.endTime = Instant.now().minusSeconds(1)
            auctionRepository.saveAndFlush(entity)

            auctionService.closeAuction(auction.id)

            auctionService.closeAuction(auction.id)

            val event = receivedPayload.get(5, TimeUnit.SECONDS)
            assertNotNull(event)
            assertEquals(auction.id, event.auctionId)
            assertEquals(AuctionStatus.ENDED, event.status)
            assertEquals(bobAuth.userId, event.winnerId)
            assertEquals(0, BigDecimal("250.0000").compareTo(event.finalPrice))
            assertTrue(event.reserveMet)
        } finally {
            session.disconnect()
            stompClient.stop()
        }
    }
}