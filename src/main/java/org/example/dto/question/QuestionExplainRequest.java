package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class QuestionExplainRequest {

    private Long questionId;

    private String questionText;

    private Integer topK = 10;
}
