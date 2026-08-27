package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Question payload exposed before submission. It intentionally contains no answer fields. */
@Getter
@Setter
public class PracticeQuestionView {

    private Long questionId;

    private String subject;

    private String questionType;

    private Integer year;

    private String questionTag;

    private Integer difficulty;

    private String stem;

    private List<PracticeOptionView> options = new ArrayList<>();
}
