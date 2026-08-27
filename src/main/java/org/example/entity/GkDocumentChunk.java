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
public class GkDocumentChunk {

    private Long id;

    private Long documentId;

    private Integer chunkNo;

    private String chunkContent;

    private String milvusPointId;

    private LocalDateTime createdAt;

    // Joined document fields used by lexical retrieval; not physical chunk columns.
    private String documentTitle;

    private String sourcePath;

    private String docType;
}
