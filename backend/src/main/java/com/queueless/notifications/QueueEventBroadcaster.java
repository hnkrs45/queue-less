package com.queueless.notifications;

import com.queueless.ticketing.service.QueueChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Publishes lightweight revision hints ONLY after the database transaction commits.
 * Rolled-back transactions publish nothing.
 */
@Component
public class QueueEventBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(QueueEventBroadcaster.class);

    private final SimpMessagingTemplate messagingTemplate;

    public QueueEventBroadcaster(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onQueueChanged(QueueChangedEvent event) {
        try {
            Map<String, Object> boardHint = Map.of(
                    "queueId", event.queueId().toString(),
                    "revision", event.revision());
            messagingTemplate.convertAndSend("/topic/queues/" + event.queueId() + "/board", (Object) boardHint);

            if (event.ticketOwnerId() != null) {
                Map<String, Object> ticketHint = new LinkedHashMap<>();
                ticketHint.put("queueId", event.queueId().toString());
                ticketHint.put("revision", event.revision());
                if (event.ticketStatus() != null) {
                    ticketHint.put("status", event.ticketStatus());
                }
                messagingTemplate.convertAndSendToUser(
                        event.ticketOwnerId().toString(),
                        "/queue/tickets",
                        (Object) ticketHint);
            }
        } catch (Exception ex) {
            log.warn("Failed to broadcast STOMP hint for queue {} rev {}", event.queueId(), event.revision(), ex);
        }
    }
}
