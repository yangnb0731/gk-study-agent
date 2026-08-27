package org.example.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.example.dto.question.QuestionOptionView;
import org.example.dto.question.QuestionSimilarityRequest;
import org.example.dto.question.QuestionSimilarityResponse;
import org.example.dto.question.SimilarQuestionItem;
import org.example.entity.GkQuestion;
import org.example.entity.GkQuestionOption;
import org.example.mapper.GkQuestionMapper;
import org.example.mapper.GkQuestionOptionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class QuestionSimilarityService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionSimilarityService.class);
    private static final String SOURCE_TYPE_REAL_EXAM = "real_exam";
    private static final int DEFAULT_TOP_K = 10;
    private static final int MAX_TOP_K = 20;
    @Autowired
    private HybridSearchService hybridSearchService;

    @Autowired
    private GkQuestionMapper questionMapper;

    @Autowired
    private GkQuestionOptionMapper questionOptionMapper;

    @Autowired
    private QuestionSimilarityCacheService questionSimilarityCacheService;

    public QuestionSimilarityResponse searchSimilarQuestions(QuestionSimilarityRequest request) {
        if (request == null || request.getQuestion() == null || request.getQuestion().isBlank()) {
            throw new IllegalArgumentException("题目内容不能为空");
        }

        int topK = request.getTopK() == null || request.getTopK() <= 0 ? DEFAULT_TOP_K : Math.min(request.getTopK(), MAX_TOP_K);
        logger.info("开始搜索真题相似题, topK: {}", topK);

        QuestionSimilarityResponse response = questionSimilarityCacheService.getOrLoad(request, () -> {
            List<VectorSearchService.SearchResult> searchResults =
                    hybridSearchService.searchRealQuestions(request.getQuestion(), topK);

            QuestionSimilarityResponse loaded = new QuestionSimilarityResponse();
            loaded.setQuery(request.getQuestion());
            loaded.setTopK(topK);

            for (VectorSearchService.SearchResult searchResult : searchResults) {
                SimilarQuestionItem item = buildItem(searchResult);
                if (item != null) {
                    loaded.getItems().add(item);
                }
                if (loaded.getItems().size() >= topK) {
                    break;
                }
            }

            return loaded;
        });

        response.setQuery(request.getQuestion());
        response.setTopK(topK);
        return response;
    }

    public List<SimilarQuestionItem> searchSimilarQuestionItems(String question, int topK) {
        QuestionSimilarityRequest request = new QuestionSimilarityRequest();
        request.setQuestion(question);
        request.setTopK(topK);
        return searchSimilarQuestions(request).getItems();
    }

    public SimilarQuestionItem getQuestionDetail(Long questionId) {
        if (questionId == null) {
            throw new IllegalArgumentException("题目ID不能为空");
        }

        GkQuestion question = questionMapper.selectById(questionId);
        if (question == null) {
            return null;
        }

        return toQuestionItem(question);
    }

    private SimilarQuestionItem buildItem(VectorSearchService.SearchResult searchResult) {
        if (searchResult == null) {
            return null;
        }

        Long questionId = extractQuestionId(searchResult.getMetadata());
        if (questionId == null) {
            return null;
        }

        GkQuestion question = questionMapper.selectById(questionId);
        if (question == null) {
            return null;
        }
        if (!SOURCE_TYPE_REAL_EXAM.equals(question.getSourceType())) {
            logger.debug("跳过非真题来源题目, questionId={}, sourceType={}", question.getId(), question.getSourceType());
            return null;
        }

        SimilarQuestionItem item = toQuestionItem(question);
        item.setScore(searchResult.getScore());
        item.setKeywordHitCount(searchResult.getKeywordHitCount());
        return item;
    }

    public SimilarQuestionItem toQuestionItem(GkQuestion question) {
        if (question == null) {
            return null;
        }
        return toQuestionItem(question, questionOptionMapper.selectByQuestionId(question.getId()));
    }

    public SimilarQuestionItem toQuestionItem(GkQuestion question, List<GkQuestionOption> options) {
        if (question == null) {
            return null;
        }

        SimilarQuestionItem item = new SimilarQuestionItem();
        item.setQuestionId(question.getId());
        item.setMilvusPointId(question.getMilvusPointId());
        item.setSourceType(question.getSourceType());
        item.setSubject(question.getSubject());
        item.setQuestionType(question.getQuestionType());
        item.setYear(question.getYear());
        item.setQuestionTag(question.getQuestionTag());
        item.setDifficulty(question.getDifficulty());
        item.setStem(question.getStem());
        item.setAnalysis(question.getAnalysis());
        item.setAnswer(resolveAnswer(options));
        item.getOptions().clear();

        if (options != null) {
            for (GkQuestionOption option : options) {
                QuestionOptionView optionView = new QuestionOptionView();
                optionView.setOptionKey(option.getOptionKey());
                optionView.setOptionText(option.getOptionText());
                optionView.setCorrect(option.getIsCorrect() != null && option.getIsCorrect() == 1);
                optionView.setSortOrder(option.getSortOrder());
                item.getOptions().add(optionView);
            }
        }
        return item;
    }

    private Long extractQuestionId(String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return null;
        }
        try {
            JsonObject jsonObject = JsonParser.parseString(metadata).getAsJsonObject();
            if (jsonObject.has("questionId") && !jsonObject.get("questionId").isJsonNull()) {
                return jsonObject.get("questionId").getAsLong();
            }
        } catch (Exception e) {
            logger.debug("解析 Milvus metadata 失败: {}", metadata, e);
        }
        return null;
    }

    private String resolveAnswer(List<GkQuestionOption> options) {
        if (options == null || options.isEmpty()) {
            return null;
        }

        StringBuilder builder = new StringBuilder();
        for (GkQuestionOption option : options) {
            if (option.getIsCorrect() != null && option.getIsCorrect() == 1) {
                if (builder.length() > 0) {
                    builder.append(',');
                }
                builder.append(option.getOptionKey());
            }
        }
        return builder.length() == 0 ? null : builder.toString();
    }

}
