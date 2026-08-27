package org.example.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.example.dto.ingest.IngestEventMessage;
import org.example.service.IngestJobService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;

@Configuration
@ConditionalOnProperty(prefix = "gk.ingest", name = "async-enabled", havingValue = "true")
public class RocketMqIngestConfig {

    private static final Logger logger = LoggerFactory.getLogger(RocketMqIngestConfig.class);

    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public DefaultMQProducer ingestProducer(
            @Value("${gk.ingest.rocketmq.name-server:127.0.0.1:9876}") String nameServer,
            @Value("${gk.ingest.rocketmq.producer-group:gk-ingest-producer}") String producerGroup) {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(5000);
        producer.setRetryTimesWhenSendFailed(2);
        return producer;
    }

    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public DefaultMQPushConsumer ingestConsumer(
            IngestJobService ingestJobService,
            ObjectMapper objectMapper,
            @Value("${gk.ingest.rocketmq.name-server:127.0.0.1:9876}") String nameServer,
            @Value("${gk.ingest.rocketmq.consumer-group:gk-ingest-consumer}") String consumerGroup,
            @Value("${gk.ingest.topic:gk-ingest-topic}") String topic,
            @Value("${gk.ingest.max-consume-attempts:3}") int maxConsumeAttempts) throws Exception {
        int actualMaxAttempts = Math.max(maxConsumeAttempts, 1);
        DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(consumerGroup);
        consumer.setNamesrvAddr(nameServer);
        consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET);
        consumer.setMaxReconsumeTimes(actualMaxAttempts - 1);
        consumer.subscribe(topic, "DOCUMENT_INGEST");
        consumer.registerMessageListener((MessageListenerConcurrently) (messages, context) -> {
            for (org.apache.rocketmq.common.message.MessageExt message : messages) {
                try {
                    IngestEventMessage event = objectMapper.readValue(
                            new String(message.getBody(), StandardCharsets.UTF_8), IngestEventMessage.class);
                    boolean finalAttempt = message.getReconsumeTimes() >= actualMaxAttempts - 1;
                    ingestJobService.processJob(event.getJobId(), finalAttempt);
                } catch (Exception e) {
                    logger.error("RocketMQ 入库消息消费失败, msgId={}, reconsumeTimes={}",
                            message.getMsgId(), message.getReconsumeTimes(), e);
                    return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                }
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });
        return consumer;
    }
}
