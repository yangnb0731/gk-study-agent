package org.example.dto.evaluation;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class RagEvaluationCaseResult {
    private String name;
    private String query;
    private String searchType;
    private boolean hit;
    private int expectedCount;
    private int relevantRetrievedCount;
    private double recallAtK;
    private int firstRelevantRank;
    private double reciprocalRank;
    private long latencyMs;
    private List<String> returnedKeys = new ArrayList<>();
}
