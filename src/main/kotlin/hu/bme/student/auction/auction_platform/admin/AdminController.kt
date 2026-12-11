package hu.bme.student.auction.auction_platform.admin

import hu.bme.student.auction.auction_platform.user.User
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
class AdminController(
    private val adminService: AdminService
) {

    @PatchMapping("/users/{id}/deactivate")
    fun deactivateUser(
        @PathVariable id: UUID,
        @AuthenticationPrincipal currentAdmin: User
    ): ResponseEntity<Void> {
        val adminId = requireNotNull(currentAdmin.id) { "Authenticated admin ID must not be null" }
        adminService.deactivateUser(id, adminId)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/auctions/{id}")
    fun deleteAuction(@PathVariable id: UUID): ResponseEntity<Void> {
        adminService.deleteAuction(id)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/bids/{id}")
    fun deleteBid(@PathVariable id: UUID): ResponseEntity<Void> {
        adminService.deleteBid(id)
        return ResponseEntity.noContent().build()
    }
}