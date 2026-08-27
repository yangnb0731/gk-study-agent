package org.example.dto.profile;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class UserProfileResponse {

    private Long userId;

    private String targetExam;

    private String targetRegion;

    private String targetPosition;

    private String currentStage;

    private String weakSubject;

    private String weakQuestionType;

    private BigDecimal recentAccuracy;

    private Integer wrongCount;

    private Integer correctCount;

    private String profileDescription;

    private LocalDateTime updatedAt;
}
