package org.example.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class HybridSearchService {

    private static final Logger logger = LoggerFactory.getLogger(HybridSearchService.class);
    private static final String REAL_EXAM_EXPR =
            "metadata[\"docType\"] == \"question\" && metadata[\"sourceType\"] == \"real_exam\"";

    private final VectorSearchService vectorSearchService;
    private final LexicalSearchService lexicalSearchService;
    private final DashScopeRerankerService rerankerService;

    @Value("${rag.hybrid.candidate-k:30}")
    private int candidateK;

    @Value("${rag.hybrid.rrf-k:60}")
    private int rrfK;

    @Value("${rag.hybrid.dense-max-distance:2.0}")
    private float denseMaxDistance;

    @Value("${rag.strong-distance:0.95}")
    private float strongDistance;

    public HybridSearchService(VectorSearchService vectorSearchService,
                               LexicalSearchService lexicalSearchService,
                               DashScopeRerankerService rerankerService) {
        this.vectorSearchService = vectorSearchService;
        this.lexicalSearchService = lexicalSearchService;
        this.rerankerService = rerankerService;
    }

    public List<VectorSearchService.SearchResult> searchStudyDocuments(String query, int topK) {
        int candidates = normalizeCandidateK(topK);
        List<VectorSearchService.SearchResult> dense;
        List<VectorSearchService.SearchResult> lexical;
        try {
            dense = vectorSearchService.searchStudyDocumentCandidates(query, candidates, denseMaxDistance);
        } catch (Exception e) {
            logger.warn("文档向量召回失败，继续使用词法召回: {}", e.getMessage());
            dense = List.of();
        }
        try {
            lexical = lexicalSearchService.searchStudyDocuments(query, candidates);
        } catch (Exception e) {
            logger.warn("文档词法召回失败，继续使用向量召回: {}", e.getMessage());
            lexical = List.of();
        }
        return mergeAndRerank(query, dense, lexical, topK);
    }

    public List<VectorSearchService.SearchResult> searchRealQuestions(String query, int topK) {
        int candidates = normalizeCandidateK(topK);
        List<VectorSearchService.SearchResult> dense;
        try {
            dense = vectorSearchService.searchSimilarDocuments(
                    query, candidates, REAL_EXAM_EXPR,
                    denseMaxDistance, denseMaxDistance, 0);
        } catch (Exception e) {
            logger.warn("真题 Milvus 前置过滤失败，保留词法召回并降级后置校验: {}", e.getMessage());
            try {
                dense = vectorSearchService.searchSimilarDocuments(
                        query, candidates * 2, null,
                        denseMaxDistance, denseMaxDistance, 0);
            } catch (Exception fallbackError) {
                logger.warn("真题向量召回完全不可用，继续使用词法召回: {}", fallbackError.getMessage());
                dense = List.of();
            }
        }
        List<VectorSearchService.SearchResult> lexical;
        try {
            lexical = lexicalSearchService.searchRealQuestions(query, candidates);
        } catch (Exception e) {
            logger.warn("真题词法召回失败，继续使用向量召回: {}", e.getMessage());
            lexical = List.of();
        }
        return mergeAndRerank(query, dense, lexical, topK);
    }

    private List<VectorSearchService.SearchResult> mergeAndRerank(
            String query,
            List<VectorSearchService.SearchResult> dense,
            List<VectorSearchService.SearchResult> lexical,
            int topK) {
        Map<String, VectorSearchService.SearchResult> merged = new LinkedHashMap<>();
        addDenseResults(merged, dense);
        addLexicalResults(merged, lexical);

        List<VectorSearchService.SearchResult> fused = new ArrayList<>(merged.values());
        fused.removeIf(item -> item.getDenseRank() == null && item.getLexicalRank() == null);
        for (VectorSearchService.SearchResult item : fused) {
            double score = 0D;
            if (item.getDenseRank() != null) {
                score += 1D / (Math.max(1, rrfK) + item.getDenseRank());
            }
            if (item.getLexicalRank() != null) {
                score += 1D / (Math.max(1, rrfK) + item.getLexicalRank());
            }
            item.setFusionScore(score);
        }
        fused.sort((left, right) -> Double.compare(right.getFusionScore(), left.getFusionScore()));

        DashScopeRerankerService.RerankOutcome outcome = rerankerService.rerank(query, fused, topK);
        List<VectorSearchService.SearchResult> ranked = outcome.applied()
                ? mergeRerankedWithFallback(outcome.results(), fused)
                : new ArrayList<>(fused);
        if (ranked.size() > topK) {
            ranked = new ArrayList<>(ranked.subList(0, topK));
        }
        logger.info("混合检索完成, dense={}, lexical={}, fused={}, returned={}, reranker={}",
                size(dense), size(lexical), fused.size(), ranked.size(), outcome.applied());
        return ranked;
    }

    private List<VectorSearchService.SearchResult> mergeRerankedWithFallback(
            List<VectorSearchService.SearchResult> reranked,
            List<VectorSearchService.SearchResult> fused) {
        Map<String, VectorSearchService.SearchResult> ordered = new LinkedHashMap<>();

        // RRF 已确认的强匹配作为锚点保留，避免二次排序把高置信结果挤出前排。
        if (fused != null && !fused.isEmpty() && isStrongRrfAnchor(fused.get(0))) {
            VectorSearchService.SearchResult anchor = fused.get(0);
            if (anchor.getId() != null) {
                ordered.put(anchor.getId(), anchor);
            }
        }
        if (reranked != null) {
            for (VectorSearchService.SearchResult item : reranked) {
                if (item != null && item.getId() != null) {
                    ordered.put(item.getId(), item);
                }
            }
        }
        if (fused != null) {
            for (VectorSearchService.SearchResult item : fused) {
                if (item != null && item.getId() != null) {
                    ordered.putIfAbsent(item.getId(), item);
                }
            }
        }
        return new ArrayList<>(ordered.values());
    }

    private boolean isStrongRrfAnchor(VectorSearchService.SearchResult item) {
        if (item == null) {
            return false;
        }
        boolean strongDense = item.getDenseRank() != null
                && item.getScore() <= strongDistance
                && item.getKeywordHitCount() > 0;
        boolean confirmedByBothChannels = item.getDenseRank() != null && item.getLexicalRank() != null;
        return strongDense || confirmedByBothChannels;
    }

    private void addDenseResults(Map<String, VectorSearchService.SearchResult> merged,
                                 List<VectorSearchService.SearchResult> dense) {
        if (dense == null) {
            return;
        }
        for (int i = 0; i < dense.size(); i++) {
            VectorSearchService.SearchResult result = dense.get(i);
            if (result == null || result.getId() == null) {
                continue;
            }
            result.setDenseRank(i + 1);
            merged.put(result.getId(), result);
        }
    }

    private void addLexicalResults(Map<String, VectorSearchService.SearchResult> merged,
                                   List<VectorSearchService.SearchResult> lexical) {
        if (lexical == null) {
            return;
        }
        for (int i = 0; i < lexical.size(); i++) {
            VectorSearchService.SearchResult lexicalItem = lexical.get(i);
            if (lexicalItem == null || lexicalItem.getId() == null) {
                continue;
            }
            VectorSearchService.SearchResult target = merged.get(lexicalItem.getId());
            if (target == null) {
                target = lexicalItem;
                merged.put(lexicalItem.getId(), target);
            } else {
                target.setLexicalScore(lexicalItem.getLexicalScore());
                target.setKeywordHitCount(Math.max(target.getKeywordHitCount(), lexicalItem.getKeywordHitCount()));
            }
            target.setLexicalRank(i + 1);
        }
    }

    private int normalizeCandidateK(int topK) {
        return Math.max(Math.max(topK, 1), Math.min(Math.max(candidateK, 10), 100));
    }

    private int size(List<?> values) {
        return values == null ? 0 : values.size();
    }
}
