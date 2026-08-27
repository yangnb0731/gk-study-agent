package org.example.dto.evaluation;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class RagEvaluationReport {
    private int totalCases;
    private int hitCases;
    private double hitRate;
    private double recallAtK;
    private double meanReciprocalRank;
    private double averageLatencyMs;
    private long evaluatedAt;
    private List<RagEvaluationCaseResult> caseResults = new ArrayList<>();
}
