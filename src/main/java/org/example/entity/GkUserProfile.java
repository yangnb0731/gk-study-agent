package org.example.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GkUserProfile {

    private Long userId;

    private String targetExam;

    private String targetRegion;

    private String targetPosition;

    private String currentStage;

    private String weakSubject;

    private String weakTopic;

    private BigDecimal recentAccuracy;

    private Integer wrongCount;

    private Integer correctCount;

    private LocalDateTime updatedAt;
}
