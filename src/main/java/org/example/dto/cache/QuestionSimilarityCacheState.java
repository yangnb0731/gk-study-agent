package org.example.dto.cache;

import lombok.Getter;
import lombok.Setter;
import org.example.dto.question.SimilarQuestionItem;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class QuestionSimilarityCacheState {

    private String query;

    private Integer topK;

    private Long cachedAt;

    private List<SimilarQuestionItem> items = new ArrayList<>();
}
