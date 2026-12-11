package hu.bme.student.auction.auction_platform.auction

import org.slf4j.LoggerFactory
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class AuctionEventListener(
    private val messagingTemplate: SimpMessagingTemplate
) {
    private val logger = LoggerFactory.getLogger(AuctionEventListener::class.java)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleAuctionClosed(event: AuctionClosedBroadcastPayload) {
        val destination = "/topic/auctions/${event.auctionId}/status"
        logger.debug("Broadcasting auction closure event to {}: {}", destination, event)
        messagingTemplate.convertAndSend(destination, event)
    }
}