package hu.bme.student.auction.auction_platform.user

import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

import hu.bme.student.auction.auction_platform.user.UserService

@RestController
@RequestMapping("/api/v1/users")
class UserController (
    private val userService: UserService
){
    @GetMapping("/me")
    fun getCurrentUser(
        @AuthenticationPrincipal currentUser: User): ResponseEntity<UserProfileDto> {
        val profile = UserProfileDto(
            id = currentUser.id!!,
            email = currentUser.email,
            name = currentUser.name,
            role = currentUser.role,
            balance = currentUser.balance
        )
        return ResponseEntity.ok(profile)
    }

    @PostMapping("/me/balance/deposit")
    fun depositBalance(
        @AuthenticationPrincipal currentUser: User,
        @Valid @RequestBody request: DepositRequest
    ): ResponseEntity<UserProfileDto> {
        val updated = userService.deposit(currentUser.id!!, request.amount)
        return ResponseEntity.ok(updated)
    }
}