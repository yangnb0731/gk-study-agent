package org.example.dto.evaluation;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class RagEvaluationCase {
    private String name;
    private String query;
    private String searchType = "document";
    private Integer topK = 10;
    private List<String> expectedKeys = new ArrayList<>();
}
