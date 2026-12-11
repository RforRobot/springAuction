package hu.bme.student.auction.auction_platform.config

import hu.bme.student.auction.auction_platform.auction.Auction
import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionStatus
import hu.bme.student.auction.auction_platform.bidding.Bid
import hu.bme.student.auction.auction_platform.bidding.BidRepository
import hu.bme.student.auction.auction_platform.user.Role
import hu.bme.student.auction.auction_platform.user.User
import hu.bme.student.auction.auction_platform.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit

@Component
@Profile("dev", "local")
class LocalDataSeeder(
    private val userRepository: UserRepository,
    private val auctionRepository: AuctionRepository,
    private val bidRepository: BidRepository,
    private val passwordEncoder: PasswordEncoder
) : ApplicationRunner {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    override fun run(args: ApplicationArguments) {
        if (userRepository.count() > 0) {
            log.info("Database already contains users; skipping local data seeding.")
            return
        }

        log.info("Seeding local development dataset...")

        val encodedPassword = requireNotNull(passwordEncoder.encode("Password123!"))

        val seller = userRepository.save(
            User(
                email = "seller@example.com",
                passwordHash = encodedPassword,
                name = "Alice Seller",
                role = Role.ROLE_USER,
                balance = BigDecimal("500.00")
            )
        )

        val bidder1 = userRepository.save(
            User(
                email = "bob@example.com",
                passwordHash = encodedPassword,
                name = "Bob Bidder",
                role = Role.ROLE_USER,
                balance = BigDecimal("2500.00")
            )
        )

        val bidder2 = userRepository.save(
            User(
                email = "charlie@example.com",
                passwordHash = encodedPassword,
                name = "Charlie Collector",
                role = Role.ROLE_USER,
                balance = BigDecimal("4000.00")
            )
        )

        val admin = userRepository.save(
            User(
                email = "admin@example.com",
                passwordHash = encodedPassword,
                name = "Admin User",
                role = Role.ROLE_ADMIN,
                balance = BigDecimal.ZERO
            )
        )

        val now = Instant.now()

        // Active auction with active bidding history
        val cameraAuction = auctionRepository.save(
            Auction(
                title = "Vintage Leica M3 Rangefinder Camera",
                description = "1958 double-stroke body in clean mechanical condition, recently CLA'd.",
                startingPrice = BigDecimal("450.0000"),
                reservePrice = BigDecimal("700.0000"),
                currentHighestBid = BigDecimal("620.0000"),
                status = AuctionStatus.ACTIVE,
                startTime = now.minus(2, ChronoUnit.DAYS),
                endTime = now.plus(4, ChronoUnit.HOURS),
                seller = seller
            )
        )

        bidRepository.saveAll(
            listOf(
                Bid(
                    bidAmount = BigDecimal("500.0000"),
                    auction = cameraAuction,
                    bidder = bidder1,
                    createdAt = now.minus(6, ChronoUnit.HOURS)
                ),
                Bid(
                    bidAmount = BigDecimal("575.0000"),
                    auction = cameraAuction,
                    bidder = bidder2,
                    createdAt = now.minus(3, ChronoUnit.HOURS)
                ),
                Bid(
                    bidAmount = BigDecimal("620.0000"),
                    auction = cameraAuction,
                    bidder = bidder1,
                    createdAt = now.minus(45, ChronoUnit.MINUTES)
                )
            )
        )

        // Active auction with no bids yet
        auctionRepository.save(
            Auction(
                title = "Studio Monitor Speakers (Pair)",
                description = "5-inch nearfield studio monitors with balanced XLR and TRS inputs.",
                startingPrice = BigDecimal("180.0000"),
                reservePrice = BigDecimal("220.0000"),
                currentHighestBid = null,
                status = AuctionStatus.ACTIVE,
                startTime = now.minus(3, ChronoUnit.HOURS),
                endTime = now.plus(2, ChronoUnit.DAYS),
                seller = seller
            )
        )

        // Already closed auction won by bidder1 for testing GET /api/v1/auctions/won
        val closedAuction = auctionRepository.save(
            Auction(
                title = "First Edition Clean Architecture Hardcover",
                description = "Signed copy in near-mint condition.",
                startingPrice = BigDecimal("40.0000"),
                reservePrice = BigDecimal("60.0000"),
                currentHighestBid = BigDecimal("85.0000"),
                status = AuctionStatus.ENDED, // Replace with your AuctionStatus terminal constant if named differently
                startTime = now.minus(5, ChronoUnit.DAYS),
                endTime = now.minus(1, ChronoUnit.DAYS),
                seller = seller,
                winner = bidder1
            )
        )

        bidRepository.saveAll(
            listOf(
                Bid(
                    bidAmount = BigDecimal("55.0000"),
                    auction = closedAuction,
                    bidder = bidder2,
                    createdAt = now.minus(3, ChronoUnit.DAYS)
                ),
                Bid(
                    bidAmount = BigDecimal("85.0000"),
                    auction = closedAuction,
                    bidder = bidder1,
                    createdAt = now.minus(2, ChronoUnit.DAYS)
                )
            )
        )

        log.info("Local development dataset seeded successfully (3 users, 3 auctions, 5 bids).")
    }
}