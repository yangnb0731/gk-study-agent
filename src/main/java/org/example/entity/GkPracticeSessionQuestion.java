package org.example.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class GkPracticeSessionQuestion {

    private Long id;

    private Long sessionId;

    private Long questionId;

    private Integer questionNo;

    private LocalDateTime createdAt;
}
