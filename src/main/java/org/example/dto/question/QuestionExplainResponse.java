package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class QuestionExplainResponse {

    private Long questionId;

    private String query;

    private String explanation;

    private SimilarQuestionItem sourceQuestion;

    private final List<SimilarQuestionItem> similarQuestions = new ArrayList<>();
}
