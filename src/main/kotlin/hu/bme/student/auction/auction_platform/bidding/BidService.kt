package hu.bme.student.auction.auction_platform.bidding

import hu.bme.student.auction.auction_platform.auction.Auction
import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionStatus
import hu.bme.student.auction.auction_platform.common.ResourceNotFoundException
import hu.bme.student.auction.auction_platform.user.User
import hu.bme.student.auction.auction_platform.user.UserRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@Service
class BidService(
    private val bidRepository: BidRepository,
    private val auctionRepository: AuctionRepository,
    private val eventPublisher: ApplicationEventPublisher,
    private val userRepository: UserRepository
) {

    @Transactional
    fun placeBid(auctionId: UUID, bidder: User, request: PlaceBidRequest): BidResponse {
        val now = Instant.now()

        // Lock Auction
        val auction = auctionRepository.findByIdWithPessimisticLock(auctionId)
            ?: throw ResourceNotFoundException("Auction with id $auctionId not found")

        validateAuctionAcceptingBids(auction, now)

        val bidderId = requireNotNull(bidder.id) { "Bidder ID must not be null" }
        if (auction.seller.id == bidderId) {
            throw SelfBiddingProhibitedException("Sellers are prohibited from bidding on their own listings")
        }

        val minimumRequired = calculateMinimumRequiredBid(auction)
        if (request.bidAmount < minimumRequired) {
            throw InvalidBidException("Bid of ${request.bidAmount} is insufficient. Minimum required bid is $minimumRequired")
        }

        val previousHighestBid = bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
        val previousBidderId = previousHighestBid?.bidder?.id

        // Lock User(s) in deterministic UUID order
        val lockedUsers = lockUsersInOrder(listOfNotNull(bidderId, previousBidderId))
        val lockedBidder = lockedUsers.getValue(bidderId)

        if (previousHighestBid != null && previousBidderId == bidderId) {
            // Bidder is raising their own highest bid: only hold the delta
            val additionalHold = request.bidAmount.subtract(previousHighestBid.bidAmount)
            if (lockedBidder.balance < additionalHold) {
                throw InsufficientBalanceException("Insufficient balance. Required additional hold: $additionalHold")
            }
            lockedBidder.balance = lockedBidder.balance.subtract(additionalHold)
        } else {
            if (lockedBidder.balance < request.bidAmount) {
                throw InsufficientBalanceException("Insufficient balance. Required: ${request.bidAmount}")
            }
            lockedBidder.balance = lockedBidder.balance.subtract(request.bidAmount)

            if (previousHighestBid != null && previousBidderId != null) {
                val lockedPreviousBidder = lockedUsers.getValue(previousBidderId)
                lockedPreviousBidder.balance = lockedPreviousBidder.balance.add(previousHighestBid.bidAmount)
            }
        }

        val bid = bidRepository.save(
            Bid(
                bidAmount = request.bidAmount,
                auction = auction,
                bidder = lockedBidder,
                createdAt = now
            )
        )

        auction.currentHighestBid = request.bidAmount

        val response = BidResponse.fromEntity(bid)
        broadcastBidUpdate(response)

        return response
    }

    private fun lockUsersInOrder(userIds: List<UUID>): Map<UUID, User> {
        return userIds.distinct().sorted().associateWith { id ->
            userRepository.findByIdWithPessimisticLock(id)
                ?: throw ResourceNotFoundException("User with id $id not found")
        }
    }

    @Transactional(readOnly = true)
    fun getAuctionBidHistory(auctionId: UUID, pageable: Pageable): Page<BidResponse> {
        if (!auctionRepository.existsById(auctionId)) {
            throw ResourceNotFoundException("Auction with id $auctionId not found")
        }
        return bidRepository.findAllByAuctionIdOrderByCreatedAtDesc(auctionId, pageable)
            .map { BidResponse.fromEntity(it) }
    }

    @Transactional(readOnly = true)
    fun getUserBids(bidderId: UUID, pageable: Pageable): Page<BidResponse> {
        return bidRepository.findAllByBidderIdOrderByCreatedAtDesc(bidderId, pageable)
            .map { BidResponse.fromEntity(it) }
    }

    private fun validateAuctionAcceptingBids(auction: Auction, now: Instant) {
        if (auction.status != AuctionStatus.ACTIVE) {
            throw AuctionNotActiveException("Cannot bid on auction with status: ${auction.status}")
        }
        if (now.isBefore(auction.startTime)) {
            throw AuctionNotActiveException("Auction has not started yet")
        }
        if (now.isAfter(auction.endTime)) {
            throw AuctionNotActiveException("Auction has already expired")
        }
    }

    private fun calculateMinimumRequiredBid(auction: Auction): BigDecimal {
        val currentMax = auction.currentHighestBid
        return if (currentMax == null || currentMax.compareTo(BigDecimal.ZERO) == 0) {
            auction.startingPrice
        } else {
            currentMax.add(BigDecimal("1"))
        }
    }

    private fun broadcastBidUpdate(bidResponse: BidResponse) {
        val payload = BidBroadcastPayload(
            auctionId = bidResponse.auctionId,
            newHighestBid = bidResponse.bidAmount,
            highestBidderId = bidResponse.bidderId,
            bidId = bidResponse.id,
            timestamp = bidResponse.createdAt
        )
        eventPublisher.publishEvent(payload)
    }
}