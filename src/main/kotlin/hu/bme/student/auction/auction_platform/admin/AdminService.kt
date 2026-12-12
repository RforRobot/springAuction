package hu.bme.student.auction.auction_platform.admin

import hu.bme.student.auction.auction_platform.auction.AuctionRepository
import hu.bme.student.auction.auction_platform.auction.AuctionStatus
import hu.bme.student.auction.auction_platform.bidding.BidRepository
import hu.bme.student.auction.auction_platform.common.ResourceNotFoundException
import hu.bme.student.auction.auction_platform.user.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class AdminService(
    private val userRepository: UserRepository,
    private val auctionRepository: AuctionRepository,
    private val bidRepository: BidRepository
) {

    @Transactional
    fun deactivateUser(targetUserId: UUID, currentAdminId: UUID) {
        if (targetUserId == currentAdminId) {
            throw IllegalArgumentException("Admins cannot deactivate their own account")
        }

        val user = userRepository.findById(targetUserId)
            .orElseThrow { ResourceNotFoundException("User not found with id: $targetUserId") }

        user.enabled = false
        userRepository.save(user)
    }

    @Transactional
    fun deleteAuction(auctionId: UUID) {
        val auction = auctionRepository.findByIdWithPessimisticLock(auctionId)
            ?: throw ResourceNotFoundException("Auction not found with id: $auctionId")

        if (auction.status == AuctionStatus.ACTIVE && auction.currentHighestBid != null) {
            val topBid = bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
            if (topBid != null) {
                val topBidder = userRepository.findByIdWithPessimisticLock(topBid.bidder.id!!)
                topBidder?.let { it.balance = it.balance.add(topBid.bidAmount) }
            }
        }

        bidRepository.deleteAllByAuctionId(auctionId)
        auctionRepository.deleteById(auctionId)
    }

    @Transactional
    fun deleteBid(bidId: UUID) {
        val bid = bidRepository.findById(bidId)
            .orElseThrow { ResourceNotFoundException("Bid not found with id: $bidId") }

        val auctionId = requireNotNull(bid.auction.id) { "Auction ID must not be null" }
        val auction = auctionRepository.findByIdWithPessimisticLock(auctionId)
            ?: throw ResourceNotFoundException("Auction not found with id: $auctionId")

        val currentTopBid = bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
        val wasHighestBid = currentTopBid?.id == bid.id
        val deletedBidderId = requireNotNull(bid.bidder.id) { "Bidder ID must not be null" }
        val deletedAmount = bid.bidAmount

        bidRepository.delete(bid)
        bidRepository.flush()

        val nextHighestBid = bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
        auction.currentHighestBid = nextHighestBid?.bidAmount
        auctionRepository.save(auction)

        if (auction.status == AuctionStatus.ACTIVE && wasHighestBid) {
            val nextBidderId = nextHighestBid?.bidder?.id
            val lockedUsers = listOfNotNull(deletedBidderId, nextBidderId)
                .distinct()
                .sorted()
                .associateWith { id ->
                    userRepository.findByIdWithPessimisticLock(id)
                        ?: throw ResourceNotFoundException("User not found with id: $id")
                }

            val deletedBidder = lockedUsers.getValue(deletedBidderId)
            if (nextHighestBid == null) {
                deletedBidder.balance = deletedBidder.balance.add(deletedAmount)
            } else if (nextBidderId == deletedBidderId) {
                deletedBidder.balance = deletedBidder.balance.add(deletedAmount.subtract(nextHighestBid.bidAmount))
            } else {
                deletedBidder.balance = deletedBidder.balance.add(deletedAmount)
                val nextBidder = lockedUsers.getValue(nextBidderId!!)
                nextBidder.balance = nextBidder.balance.subtract(nextHighestBid.bidAmount)
            }
        }
    }
}