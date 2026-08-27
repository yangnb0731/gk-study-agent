package org.example.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GkPracticeSession {

    private Long id;

    private Long userId;

    private String sessionType;

    private String status;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;
}
