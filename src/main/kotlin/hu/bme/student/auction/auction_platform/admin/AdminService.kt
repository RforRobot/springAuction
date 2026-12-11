package hu.bme.student.auction.auction_platform.admin

import hu.bme.student.auction.auction_platform.auction.AuctionRepository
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
        if (!auctionRepository.existsById(auctionId)) {
            throw ResourceNotFoundException("Auction not found with id: $auctionId")
        }

        bidRepository.deleteAllByAuctionId(auctionId)
        auctionRepository.deleteById(auctionId)
    }

    @Transactional
    fun deleteBid(bidId: UUID) {
        val bid = bidRepository.findById(bidId)
            .orElseThrow { ResourceNotFoundException("Bid not found with id: $bidId") }

        val auction = bid.auction
        val auctionId = requireNotNull(auction.id) { "Auction ID must not be null" }

        bidRepository.delete(bid)
        bidRepository.flush()

        val nextHighestBid = bidRepository.findTopByAuctionIdOrderByBidAmountDesc(auctionId)
        auction.currentHighestBid = nextHighestBid?.bidAmount
        auctionRepository.save(auction)
    }
}