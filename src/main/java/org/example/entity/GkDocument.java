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
public class GkDocument {

    private Long id;

    private String docType;

    private String title;

    private String subject;

    private String sourceFileName;

    private String sourcePath;

    private String content;

    private String summary;

    private String milvusPointId;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
