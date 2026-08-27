package org.example.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class GkIngestJob {
    private Long id;
    private String jobKey;
    private String fileName;
    private String filePath;
    private String docType;
    private String status;
    private Integer progress;
    private Integer retryCount;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
