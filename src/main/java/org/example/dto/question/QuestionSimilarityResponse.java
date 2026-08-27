package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class QuestionSimilarityResponse {

    private String query;
    private int topK;
    private final List<SimilarQuestionItem> items = new ArrayList<>();
}
