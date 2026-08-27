package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class PracticeSubmitRequest {

    private Long sessionId;

    private List<PracticeAnswerItem> answers = new ArrayList<>();
}
