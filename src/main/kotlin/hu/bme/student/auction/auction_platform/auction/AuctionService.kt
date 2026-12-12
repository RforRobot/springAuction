package hu.bme.student.auction.auction_platform.auction

import hu.bme.student.auction.auction_platform.bidding.BidRepository
import hu.bme.student.auction.auction_platform.common.ResourceNotFoundException
import hu.bme.student.auction.auction_platform.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.util.NoSuchElementException
import java.util.UUID

@Service
@Transactional(readOnly = true)
class AuctionService(
    private val auctionRepository: AuctionRepository,
    private val userRepository: UserRepository,
    private val bidRepository: BidRepository,
    private val eventPublisher: ApplicationEventPublisher
) {

    companion object {
        private val logger = LoggerFactory.getLogger(AuctionService::class.java)
    }

    @Transactional
    fun createAuction(request: CreateAuctionRequest, sellerEmail: String): AuctionResponse {
        val normalizedEmail = sellerEmail.trim().lowercase()
        val seller = userRepository.findByEmail(normalizedEmail)
            ?: throw ResourceNotFoundException("Authenticated seller not found")

        request.reservePrice?.let {
            require(it >= request.startingPrice) { "Reserve price cannot be lower than the starting price" }
        }

        val auction = Auction(
            title = request.title.trim(),
            description = request.description.trim(),
            startingPrice = request.startingPrice,
            reservePrice = request.reservePrice,
            endTime = request.endTime,
            seller = seller
        )

        return AuctionResponse.fromEntity(auctionRepository.save(auction))
    }

    fun getAuctionById(id: UUID): AuctionResponse {
        val auction = auctionRepository.findByIdWithSellerAndWinner(id)
            .orElseThrow { ResourceNotFoundException("Auction not found with ID: $id") }
        return AuctionResponse.fromEntity(auction)
    }

    fun getActiveAuctions(pageable: Pageable): Page<AuctionResponse> {
        return auctionRepository.findAllByStatus(AuctionStatus.ACTIVE, pageable)
            .map { AuctionResponse.fromEntity(it) }
    }

    fun getAuctionsBySeller(sellerId: UUID, pageable: Pageable): Page<AuctionResponse> {
        return auctionRepository.findAllBySellerId(sellerId, pageable)
            .map { AuctionResponse.fromEntity(it) }
    }

    fun getWonAuctions(winnerId: UUID, pageable: Pageable): Page<AuctionResponse> {
        return auctionRepository.findAllByWinnerId(winnerId, pageable)
            .map { AuctionResponse.fromEntity(it) }
    }

    @Transactional
    fun cancelAuction(auctionId: UUID, requestedByUserEmail: String): AuctionResponse {

        val auction = auctionRepository.findByIdWithPessimisticLock(auctionId)
            ?: throw ResourceNotFoundException("Auction not found with ID: $auctionId")

        val normalizedEmail = requestedByUserEmail.trim().lowercase()
        if (auction.seller.email != normalizedEmail) {
            throw AccessDeniedException("You are not authorized to cancel this auction")
        }

        if (auction.status != AuctionStatus.ACTIVE) {
            throw AuctionCancellationException("Only ACTIVE auctions can be cancelled")
        }
        if (auction.currentHighestBid != null) {
            throw AuctionCancellationException("Cannot cancel an auction that has already received bids")
        }

        val now = Instant.now()
        auction.status = AuctionStatus.CANCELLED
        val savedAuction = auctionRepository.save(auction)

        eventPublisher.publishEvent(
            AuctionClosedBroadcastPayload(
                auctionId = savedAuction.id!!,
                status = AuctionStatus.CANCELLED,
                finalPrice = null,
                winnerId = null,
                reserveMet = false,
                closedAt = now
            )
        )

        return AuctionResponse.fromEntity(savedAuction)
    }

    fun findExpiredAuctionIds(): List<UUID> {
        return auctionRepository.findExpiredAuctions(
            status = AuctionStatus.ACTIVE,
            cutoff = Instant.now()
        ).mapNotNull { it.id }
    }

    // Isolated transaction
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun closeAuction(auctionId: UUID) {
        val auction = auctionRepository.findByIdWithPessimisticLock(auctionId) ?: return

        if (auction.status != AuctionStatus.ACTIVE) {
            return
        }

        val now = Instant.now()
        if (auction.endTime.isAfter(now)) {
            return
        }

        val topBid = if (auction.currentHighestBid != null) {
            bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
        } else {
            null
        }

        val reserveMet = auction.reservePrice?.let { reserve ->
            (auction.currentHighestBid ?: BigDecimal.ZERO) >= reserve
        } ?: true

        val winningBid = if (topBid != null && reserveMet) topBid else null

        if (winningBid != null) {
            val seller = userRepository.findByIdWithPessimisticLock(auction.seller.id!!)
                ?: throw ResourceNotFoundException("Seller not found with ID: ${auction.seller.id}")
            seller.balance = seller.balance.add(winningBid.bidAmount)
        } else if (topBid != null) {
            val topBidder = userRepository.findByIdWithPessimisticLock(topBid.bidder.id!!)
                ?: throw ResourceNotFoundException("Bidder not found with ID: ${topBid.bidder.id}")
            topBidder.balance = topBidder.balance.add(topBid.bidAmount)
        }

        auction.status = AuctionStatus.ENDED
        auction.winner = winningBid?.bidder
        auctionRepository.save(auction)

        if (winningBid != null) {
            logger.info(
                "Auction {} closed successfully. Winner: {}, Winning bid: {}",
                auction.id,
                winningBid.bidder.id,
                winningBid.bidAmount
            )
        } else {
            logger.info("Auction {} ended with no winner (reserve not met or no bids placed).", auction.id)
        }

        eventPublisher.publishEvent(
            AuctionClosedBroadcastPayload(
                auctionId = auction.id!!,
                status = AuctionStatus.ENDED,
                finalPrice = winningBid?.bidAmount ?: auction.currentHighestBid,
                winnerId = winningBid?.bidder?.id,
                reserveMet = reserveMet,
                closedAt = now
            )
        )
    }
}