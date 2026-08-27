package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class QuestionImportResult {

    private String fileName;
    private String savedPath;
    private int parsedCount;
    private int successCount;
    private int insertedCount;
    private int updatedCount;
    private int failedCount;
    private String errorMessage;
    private final List<QuestionImportItemResult> items = new ArrayList<>();
}
