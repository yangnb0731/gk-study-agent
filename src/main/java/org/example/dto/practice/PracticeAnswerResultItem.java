package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PracticeAnswerResultItem {

    private Long questionId;

    private String userAnswer;

    private String correctAnswer;

    private boolean correct;

    private Integer answerSeconds;

    private String aiFeedback;
}
