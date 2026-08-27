package org.example.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GkPracticeAnswer {

    private Long id;

    private Long sessionId;

    private Long questionId;

    private String userAnswer;

    private Integer isCorrect;

    private Integer answerSeconds;

    private String aiFeedback;

    private LocalDateTime answeredAt;
}
