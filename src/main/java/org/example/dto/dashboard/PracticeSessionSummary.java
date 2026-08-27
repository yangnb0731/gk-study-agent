package org.example.dto.dashboard;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class PracticeSessionSummary {

    private Long sessionId;

    private String sessionType;

    private String status;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private Integer totalCount;

    private Integer correctCount;

    private Integer wrongCount;

    private BigDecimal accuracy;

    private Long durationSeconds;
}
