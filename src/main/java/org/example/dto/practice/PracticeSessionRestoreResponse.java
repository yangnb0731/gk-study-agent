package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@Setter
public class PracticeSessionRestoreResponse {

    private Long sessionId;

    private Long userId;

    private String sessionType;

    private String status;

    private String sourceText;

    private Long createdAt;

    private Long updatedAt;

    private List<PracticeQuestionView> questions = new ArrayList<>();

    private Map<Long, String> answers = new LinkedHashMap<>();
}
