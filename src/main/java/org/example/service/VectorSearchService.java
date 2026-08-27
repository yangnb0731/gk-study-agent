package org.example.service;

import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.SearchResults;
import io.milvus.param.R;
import io.milvus.param.dml.SearchParam;
import io.milvus.response.SearchResultsWrapper;
import lombok.Getter;
import lombok.Setter;
import org.example.constant.MilvusConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 向量搜索服务
 * 负责从 Milvus 中搜索相似向量
 */
@Service
public class VectorSearchService {

    private static final Logger logger = LoggerFactory.getLogger(VectorSearchService.class);

    @Autowired
    private ObjectProvider<MilvusServiceClient> milvusClientProvider;

    @Autowired
    private VectorEmbeddingService embeddingService;

    @Value("${rag.max-distance:1.25}")
    private float maxDistance;

    @Value("${rag.strong-distance:0.95}")
    private float strongDistance;

    @Value("${rag.min-keyword-hits:2}")
    private int minKeywordHits;

    @Value("${rag.candidate-multiplier:3}")
    private int candidateMultiplier;

    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{IsHan}A-Za-z0-9]+");

    /**
     * 搜索相似文档
     * 
     * @param query 查询文本
     * @param topK 返回最相似的K个结果
     * @return 搜索结果列表
     */
    public List<SearchResult> searchSimilarDocuments(String query, int topK) {
        return searchSimilarDocuments(query, topK, null);
    }

    public List<SearchResult> searchStudyDocuments(String query, int topK) {
        int expandedTopK = Math.max(topK, topK * Math.max(candidateMultiplier, 1));
        List<SearchResult> rawResults = searchSimilarDocuments(query, expandedTopK, null);
        List<SearchResult> results = new ArrayList<>();

        for (SearchResult result : rawResults) {
            if (!isQuestionVector(result)) {
                results.add(result);
            }
            if (results.size() >= topK) {
                break;
            }
        }
        return results;
    }

    public List<SearchResult> searchStudyDocumentCandidates(String query, int topK, float candidateMaxDistance) {
        try {
            return searchSimilarDocuments(query, topK,
                    "metadata[\"docType\"] != \"question\"",
                    candidateMaxDistance, candidateMaxDistance, 0);
        } catch (Exception e) {
            logger.warn("Milvus 文档元数据前置过滤失败，降级为后置过滤: {}", e.getMessage());
            List<SearchResult> raw = searchSimilarDocuments(
                    query, Math.max(topK, topK * 2), null,
                    candidateMaxDistance, candidateMaxDistance, 0);
            List<SearchResult> filtered = new ArrayList<>();
            for (SearchResult result : raw) {
                if (!isQuestionVector(result)) {
                    filtered.add(result);
                }
                if (filtered.size() >= topK) {
                    break;
                }
            }
            return filtered;
        }
    }

    public List<SearchResult> searchSimilarDocuments(String query, int topK, String expr) {
        return searchSimilarDocuments(query, topK, expr, maxDistance, strongDistance, minKeywordHits);
    }

    public List<SearchResult> searchSimilarDocuments(String query,
                                                     int topK,
                                                     String expr,
                                                     float maxDistanceOverride,
                                                     float strongDistanceOverride,
                                                     int minKeywordHitsOverride) {
        try {
            int candidateTopK = Math.max(topK, topK * Math.max(candidateMultiplier, 1));
            logger.info("开始搜索相似文档, 查询: {}, topK: {}, candidateTopK: {}, expr: {}", query, topK, candidateTopK, expr);
            MilvusServiceClient milvusClient = milvusClientProvider.getObject();

            // 1. 将查询文本向量化
            List<Float> queryVector = embeddingService.generateQueryVector(query);
            logger.debug("查询向量生成成功, 维度: {}", queryVector.size());

            // 2. 构建搜索参数
            SearchParam.Builder searchParamBuilder = SearchParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .withVectorFieldName("vector")
                    .withVectors(Collections.singletonList(queryVector))
                    .withTopK(candidateTopK)
                    .withMetricType(io.milvus.param.MetricType.L2)
                    .withOutFields(List.of("id", "content", "metadata"))
                    .withParams("{\"nprobe\":10}");

            if (expr != null && !expr.isBlank()) {
                searchParamBuilder.withExpr(expr);
            }

            SearchParam searchParam = searchParamBuilder.build();

            // 3. 执行搜索
            R<SearchResults> searchResponse = milvusClient.search(searchParam);

            if (searchResponse.getStatus() != 0) {
                throw new RuntimeException("向量搜索失败: " + searchResponse.getMessage());
            }

            // 4. 解析搜索结果
            SearchResultsWrapper wrapper = new SearchResultsWrapper(searchResponse.getData().getResults());
            List<SearchResult> results = new ArrayList<>();
            int rawCount = wrapper.getRowRecords(0).size();

            for (int i = 0; i < rawCount; i++) {
                SearchResult result = new SearchResult();
                result.setId((String) wrapper.getIDScore(0).get(i).get("id"));
                result.setContent((String) wrapper.getFieldData("content", 0).get(i));
                result.setScore(wrapper.getIDScore(0).get(i).getScore());
                result.setKeywordHitCount(countKeywordHits(query, result.getContent()));
                
                // 解析 metadata
                Object metadataObj = wrapper.getFieldData("metadata", 0).get(i);
                if (metadataObj != null) {
                    result.setMetadata(metadataObj.toString());
                }

                boolean accepted = isRelevant(result, maxDistanceOverride, strongDistanceOverride, minKeywordHitsOverride);
                logger.info("检索候选: score={}, keywordHits={}, accepted={}",
                        result.getScore(), result.getKeywordHitCount(), accepted);

                if (accepted) {
                    results.add(result);
                }

                if (results.size() >= topK) {
                    break;
                }
            }

            logger.info("搜索完成, 原始返回 {} 个, 过滤后 {} 个, strongDistance={}, maxDistance={}, minKeywordHits={}",
                    rawCount, results.size(), strongDistanceOverride, maxDistanceOverride, minKeywordHitsOverride);
            return results;

        } catch (Exception e) {
            logger.error("搜索相似文档失败", e);
            throw new RuntimeException("搜索失败: " + e.getMessage(), e);
        }
    }

    private boolean isRelevant(SearchResult result,
                               float maxDistanceOverride,
                               float strongDistanceOverride,
                               int minKeywordHitsOverride) {
        boolean strongSemanticMatch = result.getScore() <= strongDistanceOverride && result.getKeywordHitCount() >= 1;
        boolean keywordBackedMatch = result.getScore() <= maxDistanceOverride && result.getKeywordHitCount() >= minKeywordHitsOverride;
        return strongSemanticMatch || keywordBackedMatch;
    }

    private boolean isQuestionVector(SearchResult result) {
        if (result == null || result.getMetadata() == null) {
            return false;
        }

        String normalizedMetadata = result.getMetadata().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return normalizedMetadata.contains("\"doctype\":\"question\"")
                || normalizedMetadata.contains("doctype=question");
    }

    private int countKeywordHits(String query, String content) {
        if (query == null || query.isBlank() || content == null || content.isBlank()) {
            return 0;
        }

        String normalizedContent = normalize(content);
        int hits = 0;
        for (String term : buildQueryTerms(query)) {
            if (normalizedContent.contains(term)) {
                hits++;
            }
        }
        return hits;
    }

    private Set<String> buildQueryTerms(String query) {
        Set<String> terms = new LinkedHashSet<>();
        Matcher matcher = TOKEN_PATTERN.matcher(normalize(query));
        while (matcher.find()) {
            String token = matcher.group();
            if (token.length() < 2 || isStopTerm(token)) {
                continue;
            }

            if (token.length() <= 8) {
                terms.add(token);
            }

            int maxN = Math.min(4, token.length());
            for (int n = 2; n <= maxN; n++) {
                for (int i = 0; i <= token.length() - n; i++) {
                    String term = token.substring(i, i + n);
                    if (!isStopTerm(term)) {
                        terms.add(term);
                    }
                }
            }
        }
        return terms;
    }

    private String normalize(String text) {
        return text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private boolean isStopTerm(String term) {
        return List.of("什么", "怎么", "怎么样", "多少", "这个", "那个", "一个", "去年", "之前", "相比", "一下", "可以", "是不是")
                .contains(term);
    }

    /**
     * 搜索结果类
     */
    @Setter
    @Getter
    public static class SearchResult {
        private String id;
        private String content;
        private float score;
        private int keywordHitCount;
        private String metadata;

        private Integer denseRank;
        private Integer lexicalRank;
        private Double lexicalScore;
        private Double fusionScore;
        private Double rerankScore;

    }
}
