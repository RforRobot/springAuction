package hu.bme.student.auction.auction_platform.bidding

import org.slf4j.LoggerFactory
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class BidEventListener(
    private val messagingTemplate: SimpMessagingTemplate
) {
    private val logger = LoggerFactory.getLogger(BidEventListener::class.java)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleBidPlaced(event: BidBroadcastPayload) {
        val destination = "/topic/auctions/${event.auctionId}/bids"
        logger.debug("Broadcasting bid update event to {}: {}", destination, event)
        messagingTemplate.convertAndSend(destination, event)
    }
}