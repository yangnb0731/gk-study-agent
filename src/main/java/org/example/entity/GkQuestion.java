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
public class GkQuestion {

    private Long id;

    private String sourceType;

    private String subject;

    private String questionType;

    private Integer year;

    private String questionTag;

    private Integer difficulty;

    private String stem;

    private String stemHash;

    private String analysis;

    private String milvusPointId;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
