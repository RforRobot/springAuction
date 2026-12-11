package hu.bme.student.auction.auction_platform

import hu.bme.student.auction.auction_platform.auction.AuctionResponse
import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionService
import hu.bme.student.auction.auction_platform.auction.AuctionStatus
import hu.bme.student.auction.auction_platform.auction.CreateAuctionRequest
import hu.bme.student.auction.auction_platform.bidding.PlaceBidRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.client.expectBody
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit

class AuctionAndBiddingIntegrationTest : BaseIntegrationTest() {

    @Autowired
    private lateinit var auctionService: AuctionService

    @Autowired
    private lateinit var auctionRepository: AuctionRepository

    @Test
    fun `seeded won auction is returned by GET auctions won for bob`() {
        val bobAuth = login("bob@example.com")

        val body = client.get()
            .uri("/api/v1/auctions/won")
            .header("Authorization", "Bearer ${bobAuth.token}")
            .exchange()
            .expectStatus().isOk
            .expectBody(String::class.java)
            .returnResult()
            .responseBody!!

        assertTrue(body.contains("First Edition Clean Architecture Hardcover"))
    }

    @Test
    fun `full auction lifecycle - create, enforce bid rules, close, and persist winner`() {
        val sellerAuth = login("seller@example.com")
        val bobAuth = login("bob@example.com")
        val charlieAuth = login("charlie@example.com")

        val created = client.post()
            .uri("/api/v1/auctions")
            .header("Authorization", "Bearer ${sellerAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                CreateAuctionRequest(
                    title = "Integration Test Mechanical Keyboard",
                    description = "Custom aluminum 65% board",
                    startingPrice = BigDecimal("100.0000"),
                    reservePrice = BigDecimal("120.0000"),
                    endTime = Instant.now().plus(1, ChronoUnit.HOURS)
                )
            )
            .exchange()
            .expectStatus().isCreated
            .expectBody<AuctionResponse>()
            .returnResult()
            .responseBody!!

        // Seller cannot bid on their own auction
        client.post()
            .uri("/api/v1/auctions/${created.id}/bids")
            .header("Authorization", "Bearer ${sellerAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("110.0000")))
            .exchange()
            .expectStatus().is4xxClientError

        // Bob places bid; Charlie outbids Bob
        client.post()
            .uri("/api/v1/auctions/${created.id}/bids")
            .header("Authorization", "Bearer ${bobAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("110.0000")))
            .exchange()
            .expectStatus().isCreated

        client.post()
            .uri("/api/v1/auctions/${created.id}/bids")
            .header("Authorization", "Bearer ${charlieAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("150.0000")))
            .exchange()
            .expectStatus().isCreated

        // Close auction and verify Charlie is persisted as winner
        val entity = auctionRepository.findById(created.id).orElseThrow()
        entity.endTime = Instant.now().minusSeconds(1)
        auctionRepository.saveAndFlush(entity)

        auctionService.closeAuction(created.id)

        val closed = client.get()
            .uri("/api/v1/auctions/${created.id}")
            .exchange()
            .expectStatus().isOk
            .expectBody<AuctionResponse>()
            .returnResult()
            .responseBody!!

        assertEquals(AuctionStatus.ENDED, closed.status)
        assertEquals(charlieAuth.userId, closed.winnerId)
        assertEquals(0, BigDecimal("150.0000").compareTo(closed.currentHighestBid))
    }
}