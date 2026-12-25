package com.queueless.notifications;

import com.queueless.common.security.JwtService;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Enforces STOMP security rules from AGENTS.md section 7:
 * - Authenticates optional/provided JWT on STOMP CONNECT (anonymous allowed for board topic only).
 * - Authorizes every SUBSCRIBE:
 *   * /topic/queues/{uuid}/board -> public (anonymous or authenticated)
 *   * /user/queue/tickets        -> authenticated user ONLY (receives only their own events)
 *   * anything else              -> rejected
 * - Rejects ALL client SEND frames.
 */
@Component
public class StompSecurityInterceptor implements ChannelInterceptor {

    private static final Pattern BOARD_TOPIC_PATTERN =
            Pattern.compile("^/topic/queues/[0-9a-fA-F\\-]{36}/board$");
    private static final String PRIVATE_TICKET_QUEUE = "/user/queue/tickets";

    private final JwtService jwtService;

    public StompSecurityInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring(7).trim();
                try {
                    UUID userId = jwtService.verifyAndExtractUserId(token);
                    Authentication auth = new UsernamePasswordAuthenticationToken(userId.toString(), null, List.of());
                    accessor.setUser(auth);
                } catch (Exception ex) {
                    throw new MessageDeliveryException("Invalid JWT token on STOMP CONNECT.");
                }
            }
            return message;
        }

        if (command == StompCommand.SEND) {
            throw new MessageDeliveryException("Client SEND frames are not permitted.");
        }

        if (command == StompCommand.SUBSCRIBE) {
            String destination = accessor.getDestination();
            if (destination == null) {
                throw new MessageDeliveryException("Missing SUBSCRIBE destination.");
            }
            if (BOARD_TOPIC_PATTERN.matcher(destination).matches()) {
                return message;
            }
            if (PRIVATE_TICKET_QUEUE.equals(destination)) {
                if (accessor.getUser() == null || accessor.getUser().getName() == null) {
                    throw new MessageDeliveryException("Authentication required to subscribe to private ticket updates.");
                }
                return message;
            }
            throw new MessageDeliveryException("Subscription to destination is not permitted: " + destination);
        }

        return message;
    }
}
