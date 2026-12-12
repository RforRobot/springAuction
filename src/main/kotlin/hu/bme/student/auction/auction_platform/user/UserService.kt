package hu.bme.student.auction.auction_platform.user

import hu.bme.student.auction.auction_platform.common.ResourceNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.util.UUID

@Service
class UserService(
    private val userRepository: UserRepository
) {

    @Transactional
    fun deposit(userId: UUID, amount: BigDecimal): UserProfileDto {
        val user = userRepository.findByIdWithPessimisticLock(userId)
            ?: throw ResourceNotFoundException("User not found with id: $userId")

        user.balance = user.balance.add(amount)
        val saved = userRepository.save(user)

        return UserProfileDto(
            id = saved.id!!,
            email = saved.email,
            name = saved.name,
            role = saved.role,
            balance = saved.balance
        )
    }
}