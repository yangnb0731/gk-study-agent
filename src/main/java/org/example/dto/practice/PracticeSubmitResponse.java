package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class PracticeSubmitResponse {

    private Long sessionId;

    private int totalCount;

    private int correctCount;

    private int wrongCount;

    private LocalDateTime finishedAt;

    private List<PracticeAnswerResultItem> results = new ArrayList<>();
}
