package org.example.dto.practice;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PracticeGenerateRequest {

    private Long questionId;

    private String questionText;

    private Integer count = 3;

    private Long userId;
}
