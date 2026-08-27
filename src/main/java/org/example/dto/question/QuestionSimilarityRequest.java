package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class QuestionSimilarityRequest {

    private String question;
    private Integer topK = 10;
}
