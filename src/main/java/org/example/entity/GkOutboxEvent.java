package org.example.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class GkOutboxEvent {
    private Long id;
    private String eventId;
    private String aggregateType;
    private String aggregateId;
    private String topic;
    private String tag;
    private String payload;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;
}
