package org.example.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DashScopeRerankerService {

    private static final Logger logger = LoggerFactory.getLogger(DashScopeRerankerService.class);

    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Value("${rag.reranker.enabled:true}")
    private boolean enabled;

    @Value("${rag.reranker.model:gte-rerank-v2}")
    private String model;

    @Value("${rag.reranker.min-score:0.25}")
    private double minScore;

    @Value("${spring.ai.dashscope.api-key:}")
    private String apiKey;

    public DashScopeRerankerService(ObjectMapper objectMapper,
                                    @Value("${rag.reranker.endpoint:https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank}") String endpoint) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(5000);
        requestFactory.setReadTimeout(15000);
        this.restClient = RestClient.builder()
                .baseUrl(endpoint)
                .requestFactory(requestFactory)
                .build();
    }

    public RerankOutcome rerank(String query,
                                List<VectorSearchService.SearchResult> candidates,
                                int topK) {
        if (!enabled || apiKey == null || apiKey.isBlank() || candidates == null || candidates.isEmpty()) {
            return RerankOutcome.notApplied(candidates);
        }

        try {
            List<String> documents = candidates.stream()
                    .map(VectorSearchService.SearchResult::getContent)
                    .toList();
            Map<String, Object> body = new HashMap<>();
            body.put("model", model);
            body.put("input", Map.of("query", query, "documents", documents));
            body.put("parameters", Map.of(
                    "return_documents", false,
                    // 先对全部候选排序，再由混合检索层截取最终 topK，避免低分候选被提前丢失。
                    "top_n", documents.size()
            ));

            String response = restClient.post()
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode resultsNode = objectMapper.readTree(response).path("output").path("results");
            if (!resultsNode.isArray()) {
                throw new IllegalStateException("Reranker 返回缺少 output.results");
            }

            List<VectorSearchService.SearchResult> reranked = new ArrayList<>();
            boolean[] included = new boolean[candidates.size()];
            for (JsonNode item : resultsNode) {
                int index = item.path("index").asInt(-1);
                double relevanceScore = item.path("relevance_score").asDouble(-1D);
                if (index < 0 || index >= candidates.size() || !Double.isFinite(relevanceScore)) {
                    continue;
                }
                VectorSearchService.SearchResult candidate = candidates.get(index);
                candidate.setRerankScore(relevanceScore);
                reranked.add(candidate);
                included[index] = true;
            }
            if (reranked.isEmpty()) {
                throw new IllegalStateException("Reranker 未返回有效候选结果");
            }
            reranked.sort((left, right) -> Double.compare(right.getRerankScore(), left.getRerankScore()));

            // 某些模型或接口可能只返回部分候选，保留未返回项并按 RRF 顺序兜底。
            for (int i = 0; i < candidates.size(); i++) {
                if (!included[i]) {
                    reranked.add(candidates.get(i));
                }
            }

            double topScore = reranked.get(0).getRerankScore();
            if (topScore < minScore) {
                logger.warn("Reranker 首项分数低于可信阈值，降级使用 RRF, topScore={}, minScore={}",
                        topScore, minScore);
                return RerankOutcome.notApplied(candidates);
            }
            logger.info("Reranker 精排完成, candidates={}, ranked={}, topScore={}, minScore={}",
                    candidates.size(), reranked.size(), topScore, minScore);
            return RerankOutcome.applied(reranked);
        } catch (Exception e) {
            logger.warn("Reranker 调用失败，降级使用 RRF 融合排序: {}", e.getMessage());
            return RerankOutcome.notApplied(candidates);
        }
    }

    public record RerankOutcome(boolean applied, List<VectorSearchService.SearchResult> results) {
        private static RerankOutcome applied(List<VectorSearchService.SearchResult> results) {
            return new RerankOutcome(true, results);
        }

        private static RerankOutcome notApplied(List<VectorSearchService.SearchResult> results) {
            return new RerankOutcome(false, results == null ? List.of() : results);
        }
    }
}
