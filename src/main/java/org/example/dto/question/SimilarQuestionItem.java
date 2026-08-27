package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class SimilarQuestionItem {

    private Long questionId;
    private String milvusPointId;
    private String sourceType;
    private String subject;
    private String questionType;
    private Integer year;
    private String questionTag;
    private Integer difficulty;
    private String stem;
    private String analysis;
    private String answer;
    private Float score;
    private Integer keywordHitCount;
    private final List<QuestionOptionView> options = new ArrayList<>();
}
