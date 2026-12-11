package hu.bme.student.auction.auction_platform

import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionResponse
import hu.bme.student.auction.auction_platform.auction.CreateAuctionRequest
import hu.bme.student.auction.auction_platform.bidding.BidResponse
import hu.bme.student.auction.auction_platform.bidding.PlaceBidRequest
import hu.bme.student.auction.auction_platform.user.AuthResponse
import hu.bme.student.auction.auction_platform.user.LoginRequest
import hu.bme.student.auction.auction_platform.user.RegisterRequest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.client.expectBody
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class AdminIntegrationTest : BaseIntegrationTest() {

    @Autowired
    private lateinit var auctionRepository: AuctionRepository

    @Test
    fun `admin can delete bids with highest-bid recalculation and delete auctions`() {
        val adminAuth = login("admin@example.com")
        val sellerAuth = login("seller@example.com")
        val bobAuth = login("bob@example.com")
        val charlieAuth = login("charlie@example.com")

        val auction = client.post()
            .uri("/api/v1/auctions")
            .header("Authorization", "Bearer ${sellerAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                CreateAuctionRequest(
                    title = "Disposable Admin Test Item",
                    description = "Used for testing admin deletion",
                    startingPrice = BigDecimal("50.0000"),
                    endTime = Instant.now().plus(2, ChronoUnit.HOURS)
                )
            )
            .exchange()
            .expectStatus().isCreated
            .expectBody<AuctionResponse>()
            .returnResult()
            .responseBody!!

        val firstBid = client.post()
            .uri("/api/v1/auctions/${auction.id}/bids")
            .header("Authorization", "Bearer ${bobAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("60.0000")))
            .exchange()
            .expectStatus().isCreated
            .expectBody<BidResponse>()
            .returnResult()
            .responseBody!!

        val highestBid = client.post()
            .uri("/api/v1/auctions/${auction.id}/bids")
            .header("Authorization", "Bearer ${charlieAuth.token}")
            .contentType(MediaType.APPLICATION_JSON)
            .body(PlaceBidRequest(BigDecimal("90.0000")))
            .exchange()
            .expectStatus().isCreated
            .expectBody<BidResponse>()
            .returnResult()
            .responseBody!!

        // Deletion of highest bid triggers recalc of currentHighestBid
        client.delete()
            .uri("/api/v1/admin/bids/${highestBid.id}")
            .header("Authorization", "Bearer ${adminAuth.token}")
            .exchange()
            .expectStatus().isNoContent

        val afterTopBidDeleted = auctionRepository.findById(auction.id).orElseThrow()
        assertEquals(0, BigDecimal("60.0000").compareTo(afterTopBidDeleted.currentHighestBid))

        // Deletion of remaining bid nulls currentHighestBid
        client.delete()
            .uri("/api/v1/admin/bids/${firstBid.id}")
            .header("Authorization", "Bearer ${adminAuth.token}")
            .exchange()
            .expectStatus().isNoContent

        val afterAllBidsDeleted = auctionRepository.findById(auction.id).orElseThrow()
        assertNull(afterAllBidsDeleted.currentHighestBid)

        // Delete auction
        client.delete()
            .uri("/api/v1/admin/auctions/${auction.id}")
            .header("Authorization", "Bearer ${adminAuth.token}")
            .exchange()
            .expectStatus().isNoContent

        assertFalse(auctionRepository.existsById(auction.id))
    }

    @Test
    fun `admin user deactivation blocks both existing JWT and subsequent login`() {
        val adminAuth = login("admin@example.com")
        val uniqueEmail = "temp-${UUID.randomUUID()}@example.com"

        val tempUser = client.post()
            .uri("/api/v1/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                RegisterRequest(
                    name = "Temp User",
                    email = uniqueEmail,
                    password = "Password123!"
                )
            )
            .exchange()
            .expectStatus().isCreated
            .expectBody<AuthResponse>()
            .returnResult()
            .responseBody!!

        client.patch()
            .uri("/api/v1/admin/users/${tempUser.userId}/deactivate")
            .header("Authorization", "Bearer ${adminAuth.token}")
            .exchange()
            .expectStatus().isNoContent

        // Existing JWT is now rejected on protected endpoint
        client.get()
            .uri("/api/v1/users/me/bids")
            .header("Authorization", "Bearer ${tempUser.token}")
            .exchange()
            .expectStatus().is4xxClientError

        // Login is rejected
        client.post()
            .uri("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .body(LoginRequest(email = uniqueEmail, password = "Password123!"))
            .exchange()
            .expectStatus().is4xxClientError
    }
}