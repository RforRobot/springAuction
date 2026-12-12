package hu.bme.student.auction.auction_platform.auction

open class AuctionException(message: String) : RuntimeException(message)

class AuctionCancellationException(message: String) : AuctionException(message)