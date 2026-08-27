package org.example.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.example.dto.evaluation.RagEvaluationCase;
import org.example.dto.evaluation.RagEvaluationCaseResult;
import org.example.dto.evaluation.RagEvaluationReport;
import org.example.dto.evaluation.RagEvaluationRequest;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class RagEvaluationService {

    private final HybridSearchService hybridSearchService;

    public RagEvaluationService(HybridSearchService hybridSearchService) {
        this.hybridSearchService = hybridSearchService;
    }

    public RagEvaluationReport evaluate(RagEvaluationRequest request) {
        if (request == null || request.getCases() == null || request.getCases().isEmpty()) {
            throw new IllegalArgumentException("评测用例不能为空");
        }

        RagEvaluationReport report = new RagEvaluationReport();
        double reciprocalRankSum = 0D;
        double recallSum = 0D;
        long latencySum = 0L;
        for (RagEvaluationCase evaluationCase : request.getCases()) {
            RagEvaluationCaseResult result = evaluateCase(evaluationCase);
            report.getCaseResults().add(result);
            if (result.isHit()) {
                report.setHitCases(report.getHitCases() + 1);
            }
            reciprocalRankSum += result.getReciprocalRank();
            recallSum += result.getRecallAtK();
            latencySum += result.getLatencyMs();
        }

        int total = report.getCaseResults().size();
        report.setTotalCases(total);
        report.setHitRate(round(total == 0 ? 0D : (double) report.getHitCases() / total));
        report.setRecallAtK(round(total == 0 ? 0D : recallSum / total));
        report.setMeanReciprocalRank(round(total == 0 ? 0D : reciprocalRankSum / total));
        report.setAverageLatencyMs(round(total == 0 ? 0D : (double) latencySum / total));
        report.setEvaluatedAt(System.currentTimeMillis());
        return report;
    }

    private RagEvaluationCaseResult evaluateCase(RagEvaluationCase evaluationCase) {
        validate(evaluationCase);
        int topK = Math.min(Math.max(evaluationCase.getTopK() == null ? 10 : evaluationCase.getTopK(), 1), 50);
        boolean questionSearch = "question".equalsIgnoreCase(evaluationCase.getSearchType());

        long startedAt = System.nanoTime();
        List<VectorSearchService.SearchResult> results = questionSearch
                ? hybridSearchService.searchRealQuestions(evaluationCase.getQuery(), topK)
                : hybridSearchService.searchStudyDocuments(evaluationCase.getQuery(), topK);
        long latencyMs = (System.nanoTime() - startedAt) / 1_000_000L;

        Set<String> expected = new LinkedHashSet<>();
        for (String key : evaluationCase.getExpectedKeys()) {
            if (key != null && !key.isBlank()) {
                expected.add(normalize(key));
            }
        }

        RagEvaluationCaseResult caseResult = new RagEvaluationCaseResult();
        caseResult.setName(evaluationCase.getName());
        caseResult.setQuery(evaluationCase.getQuery());
        caseResult.setSearchType(questionSearch ? "question" : "document");
        caseResult.setLatencyMs(latencyMs);

        int firstRank = 0;
        Set<String> matchedExpected = new LinkedHashSet<>();
        for (int i = 0; i < results.size(); i++) {
            Set<String> keys = extractKeys(results.get(i), questionSearch);
            caseResult.getReturnedKeys().add(keys.isEmpty() ? results.get(i).getId() : keys.iterator().next());
            for (String key : keys) {
                if (expected.contains(key)) {
                    matchedExpected.add(key);
                    if (firstRank == 0) {
                        firstRank = i + 1;
                    }
                }
            }
        }
        caseResult.setExpectedCount(expected.size());
        caseResult.setRelevantRetrievedCount(matchedExpected.size());
        caseResult.setRecallAtK(round(expected.isEmpty() ? 0D : (double) matchedExpected.size() / expected.size()));
        caseResult.setFirstRelevantRank(firstRank);
        caseResult.setHit(firstRank > 0);
        caseResult.setReciprocalRank(firstRank > 0 ? round(1D / firstRank) : 0D);
        return caseResult;
    }

    private Set<String> extractKeys(VectorSearchService.SearchResult result, boolean questionSearch) {
        Set<String> keys = new LinkedHashSet<>();
        if (result.getId() != null) {
            keys.add(normalize(result.getId()));
        }
        if (result.getMetadata() == null || result.getMetadata().isBlank()) {
            return keys;
        }
        try {
            JsonObject metadata = JsonParser.parseString(result.getMetadata()).getAsJsonObject();
            String field = questionSearch ? "questionId" : "_source";
            if (metadata.has(field) && !metadata.get(field).isJsonNull()) {
                keys.add(normalize(metadata.get(field).getAsString()));
            }
        } catch (Exception ignored) {
            // The Milvus SDK may return metadata in a non-JSON debug representation.
        }
        return keys;
    }

    private void validate(RagEvaluationCase evaluationCase) {
        if (evaluationCase == null || evaluationCase.getQuery() == null || evaluationCase.getQuery().isBlank()) {
            throw new IllegalArgumentException("评测问题不能为空");
        }
        if (evaluationCase.getExpectedKeys() == null || evaluationCase.getExpectedKeys().isEmpty()) {
            throw new IllegalArgumentException("评测用例必须配置 expectedKeys");
        }
    }

    private String normalize(String value) {
        return value.replace('\\', '/').trim().toLowerCase(Locale.ROOT);
    }

    private double round(double value) {
        return Math.round(value * 10_000D) / 10_000D;
    }
}
