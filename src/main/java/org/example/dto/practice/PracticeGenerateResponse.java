package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class PracticeGenerateResponse {

    private Long sessionId;

    private String sessionType;

    private String sourceText;

    private List<PracticeQuestionView> questions = new ArrayList<>();
}
