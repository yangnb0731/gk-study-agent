package org.example.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.common.message.Message;
import org.example.dto.ingest.IngestEventMessage;
import org.example.entity.GkOutboxEvent;
import org.example.mapper.GkOutboxEventMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
@ConditionalOnProperty(prefix = "gk.ingest", name = "async-enabled", havingValue = "true")
public class OutboxDispatchService {

    private static final Logger logger = LoggerFactory.getLogger(OutboxDispatchService.class);

    private final GkOutboxEventMapper outboxEventMapper;
    private final DefaultMQProducer producer;
    private final ObjectMapper objectMapper;
    private final IngestJobService ingestJobService;

    @Value("${gk.ingest.outbox-batch-size:20}")
    private int batchSize;

    @Value("${gk.ingest.max-publish-attempts:5}")
    private int maxPublishAttempts;

    public OutboxDispatchService(GkOutboxEventMapper outboxEventMapper,
                                 DefaultMQProducer producer,
                                 ObjectMapper objectMapper,
                                 IngestJobService ingestJobService) {
        this.outboxEventMapper = outboxEventMapper;
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.ingestJobService = ingestJobService;
    }

    @Scheduled(fixedDelayString = "${gk.ingest.outbox-poll-interval-ms:2000}")
    public void publishReadyEvents() {
        List<GkOutboxEvent> events = outboxEventMapper.selectReadyEvents(Math.max(1, Math.min(batchSize, 100)));
        for (GkOutboxEvent event : events) {
            publishOne(event);
        }
    }

    private void publishOne(GkOutboxEvent event) {
        if (outboxEventMapper.claimForSending(event.getId()) == 0) {
            return;
        }
        try {
            Message message = new Message(
                    event.getTopic(), event.getTag(), event.getEventId(),
                    event.getPayload().getBytes(StandardCharsets.UTF_8));
            producer.send(message);
            outboxEventMapper.markSent(event.getId());
            logger.info("Outbox 事件已投递, eventId={}, aggregateId={}", event.getEventId(), event.getAggregateId());
        } catch (Exception e) {
            int attempts = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
            boolean dead = attempts >= Math.max(1, maxPublishAttempts);
            int delaySeconds = Math.min(60, 1 << Math.min(attempts, 5));
            outboxEventMapper.markRetry(event.getId(), dead ? "DEAD" : "RETRY", delaySeconds);
            if (dead) {
                ingestJobService.markDispatchDead(parseJobId(event), "RocketMQ 消息投递失败: " + e.getMessage());
            }
            logger.error("Outbox 事件投递失败, eventId={}, attempts={}, dead={}",
                    event.getEventId(), attempts, dead, e);
        }
    }

    private Long parseJobId(GkOutboxEvent event) {
        try {
            return objectMapper.readValue(event.getPayload(), IngestEventMessage.class).getJobId();
        } catch (Exception ignored) {
            try {
                return Long.valueOf(event.getAggregateId());
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }
}
