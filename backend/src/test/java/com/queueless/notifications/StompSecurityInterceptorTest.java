package com.queueless.notifications;

import com.queueless.common.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StompSecurityInterceptorTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final StompSecurityInterceptor interceptor = new StompSecurityInterceptor(jwtService);

    @Test
    void anonymousCanSubscribeToPublicBoardOnly() {
        UUID queueId = UUID.randomUUID();
        Message<?> boardSub = stompMessage(StompCommand.SUBSCRIBE, "/topic/queues/" + queueId + "/board", null);
        assertDoesNotThrow(() -> interceptor.preSend(boardSub, null));

        Message<?> privateSub = stompMessage(StompCommand.SUBSCRIBE, "/user/queue/tickets", null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(privateSub, null));

        Message<?> otherSub = stompMessage(StompCommand.SUBSCRIBE, "/topic/other/secret", null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(otherSub, null));
    }

    @Test
    void authenticatedUserCanConnectAndSubscribeToOwnTickets() {
        UUID userId = UUID.randomUUID();
        when(jwtService.verifyAndExtractUserId("valid-token")).thenReturn(userId);

        StompHeaderAccessor connectAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectAccessor.addNativeHeader("Authorization", "Bearer valid-token");
        connectAccessor.setLeaveMutable(true);
        Message<?> connectMsg = MessageBuilder.createMessage(new byte[0], connectAccessor.getMessageHeaders());
        interceptor.preSend(connectMsg, null);
        assertNotNull(connectAccessor.getUser());

        StompHeaderAccessor subAccessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subAccessor.setDestination("/user/queue/tickets");
        subAccessor.setUser(connectAccessor.getUser());
        Message<?> subMsg = MessageBuilder.createMessage(new byte[0], subAccessor.getMessageHeaders());
        assertDoesNotThrow(() -> interceptor.preSend(subMsg, null));
    }

    @Test
    void clientSendFramesAreAlwaysRejected() {
        Message<?> sendMsg = stompMessage(StompCommand.SEND, "/app/anything", null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(sendMsg, null));
    }

    @Test
    void invalidJwtOnConnectThrows() {
        when(jwtService.verifyAndExtractUserId("bad")).thenThrow(new RuntimeException("bad token"));
        StompHeaderAccessor connectAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectAccessor.addNativeHeader("Authorization", "Bearer bad");
        Message<?> connectMsg = MessageBuilder.createMessage(new byte[0], connectAccessor.getMessageHeaders());
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(connectMsg, null));
    }

    private static Message<?> stompMessage(StompCommand command, String destination, String bearer) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        if (destination != null) {
            accessor.setDestination(destination);
        }
        if (bearer != null) {
            accessor.addNativeHeader("Authorization", "Bearer " + bearer);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
