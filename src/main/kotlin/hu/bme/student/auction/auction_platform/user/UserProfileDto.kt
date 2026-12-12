package hu.bme.student.auction.auction_platform.user

import java.math.BigDecimal
import java.util.UUID

import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.NotNull

data class UserProfileDto(
    val id: UUID,
    val email: String,
    val name: String,
    val role: Role,
    val balance: BigDecimal
)

data class DepositRequest(
    @field:NotNull(message = "Deposit amount is required")
    @field:DecimalMin(value = "0.01", message = "Deposit amount must be at least 0.01")
    @field:Digits(integer = 15, fraction = 4, message = "Deposit amount precision cannot exceed 19 digits with 4 decimals")
    val amount: BigDecimal
)