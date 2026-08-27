package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class QuestionImportItemResult {

    private Long questionId;
    private String milvusPointId;
    private String title;
    private String stemPreview;
    private boolean success;
    private boolean updated;
    private String message;
}
