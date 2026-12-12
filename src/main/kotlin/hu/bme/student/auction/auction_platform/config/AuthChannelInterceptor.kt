package hu.bme.student.auction.auction_platform.config

import hu.bme.student.auction.auction_platform.user.JwtService
import io.jsonwebtoken.JwtException
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.MessageDeliveryException
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.ChannelInterceptor
import org.springframework.messaging.support.MessageHeaderAccessor
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Component

@Component
class AuthChannelInterceptor(
    private val jwtService: JwtService,
    private val userDetailsService: UserDetailsService
) : ChannelInterceptor {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun preSend(message: Message<*>, channel: MessageChannel): Message<*> {
        val accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor::class.java)
            ?: return message

        when (accessor.command) {
            StompCommand.CONNECT -> authenticateConnectFrame(accessor, message)
            StompCommand.SUBSCRIBE, StompCommand.SEND -> {
                if (accessor.user == null) {
                    log.warn("Rejected unauthenticated STOMP {} frame to destination: {}", accessor.command, accessor.destination)
                    throw MessageDeliveryException(message, "Authentication required for STOMP ${accessor.command}")
                }
            }
            else -> Unit
        }

        return message
    }

    private fun authenticateConnectFrame(accessor: StompHeaderAccessor, message: Message<*>) {
        val authHeader = accessor.getFirstNativeHeader("Authorization")
            ?: accessor.getFirstNativeHeader("Auth-Token")

        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Bearer ")) {
            log.warn("Rejected STOMP CONNECT frame: missing or malformed Authorization header")
            throw MessageDeliveryException(message, "Missing or malformed Authorization header")
        }

        val token = authHeader.substring(7).trim()
        if (token.isEmpty()) {
            log.warn("Rejected STOMP CONNECT frame: empty Bearer token")
            throw MessageDeliveryException(message, "Empty Bearer token")
        }

        try {
            val username = jwtService.extractUsername(token)
                ?: throw MessageDeliveryException(message, "Invalid JWT: missing subject")

            val userDetails = userDetailsService.loadUserByUsername(username)

            if (!jwtService.isTokenValid(token, userDetails)) {
                log.warn("Rejected STOMP CONNECT frame: invalid or expired JWT for user {}", username)
                throw MessageDeliveryException(message, "Invalid or expired JWT")
            }

            if (!userDetails.isEnabled) {
                log.warn("Rejected STOMP CONNECT frame: user account {} is disabled", username)
                throw MessageDeliveryException(message, "User account is disabled")
            }

            val authentication = UsernamePasswordAuthenticationToken(
                userDetails,
                null,
                userDetails.authorities
            )
            accessor.user = authentication
            log.debug("Authenticated STOMP session for user: {}", username)
        } catch (ex: MessageDeliveryException) {
            throw ex
        } catch (ex: JwtException) {
            log.warn("Rejected STOMP CONNECT frame due to JWT error: {}", ex.message)
            throw MessageDeliveryException(message, "Invalid JWT token", ex)
        } catch (ex: UsernameNotFoundException) {
            log.warn("Rejected STOMP CONNECT frame: user not found")
            throw MessageDeliveryException(message, "Authenticated user not found", ex)
        }
    }
}