package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PracticeAnswerItem {

    private Long questionId;

    private String userAnswer;

    private Integer answerSeconds;
}
