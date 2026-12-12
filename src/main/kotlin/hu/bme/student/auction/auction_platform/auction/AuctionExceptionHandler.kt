package hu.bme.student.auction.auction_platform.auction

import hu.bme.student.auction.auction_platform.common.BaseExceptionHandler
import hu.bme.student.auction.auction_platform.common.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
class AuctionExceptionHandler : BaseExceptionHandler() {

    @ExceptionHandler(AuctionCancellationException::class)
    fun handleAuctionCancellation(
        ex: AuctionCancellationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildResponse(
            status = HttpStatus.CONFLICT,
            message = ex.message ?: "Auction cannot be cancelled",
            request = request
        )
    }
}