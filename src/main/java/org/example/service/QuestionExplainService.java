package org.example.service;

import org.example.dto.question.QuestionExplainRequest;
import org.example.dto.question.QuestionExplainResponse;
import org.example.dto.question.QuestionOptionView;
import org.example.dto.question.SimilarQuestionItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class QuestionExplainService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionExplainService.class);
    private static final int MAX_TOP_K = 10;

    @Autowired
    private RagService ragService;

    @Autowired
    private QuestionSimilarityService questionSimilarityService;

    public QuestionExplainResponse explain(QuestionExplainRequest request) {
        ExplainSource source = resolveSource(request);
        int topK = normalizeTopK(request == null ? null : request.getTopK());
        List<SimilarQuestionItem> similarQuestions = questionSimilarityService.searchSimilarQuestionItems(source.query, topK);
        similarQuestions = filterOutSourceQuestion(similarQuestions, source.questionId);

        String prompt = buildPrompt(source);
        String explanation = QuestionExplainOutputFormatter.normalize(ragService.generateText(prompt));

        QuestionExplainResponse response = new QuestionExplainResponse();
        response.setQuestionId(source.questionId);
        response.setQuery(source.query);
        response.setExplanation(explanation);
        response.setSourceQuestion(source.sourceQuestion);
        response.getSimilarQuestions().addAll(similarQuestions);

        logger.info("错题讲解完成, questionId={}, topK={}, similar={}",
                source.questionId, topK, similarQuestions.size());
        return response;
    }

    private ExplainSource resolveSource(QuestionExplainRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("题目不能为空");
        }

        if (request.getQuestionId() != null) {
            SimilarQuestionItem sourceQuestion = questionSimilarityService.getQuestionDetail(request.getQuestionId());
            if (sourceQuestion != null) {
                String query = sourceQuestion.getStem();
                return new ExplainSource(request.getQuestionId(), query, sourceQuestion);
            }
        }

        if (request.getQuestionText() == null || request.getQuestionText().isBlank()) {
            throw new IllegalArgumentException("请输入题目内容或题目ID");
        }

        return new ExplainSource(null, request.getQuestionText().trim(), null);
    }

    private String buildPrompt(ExplainSource source) {
        StringBuilder builder = new StringBuilder();
        builder.append("你是公考错题讲解老师。请只基于用户题目本身输出讲解，不要编造任何相似真题、参考真题、题目列表、练习题或新题。\n");
        builder.append("请严格输出一个 JSON 对象，不要输出 Markdown，不要输出代码块，不要输出解释性前后缀文字。\n");
        builder.append("JSON 字段必须且只能是：考点、正确答案、错因、解题步骤、同类题总结。\n");
        builder.append("字段值要求：\n");
        builder.append("1. 考点：一句话说明本题考什么。\n");
        builder.append("2. 正确答案：直接给出答案或正确判断。\n");
        builder.append("3. 错因：说明错误点或易错点。\n");
        builder.append("4. 解题步骤：分步骤说明如何判断。\n");
        builder.append("5. 同类题总结：只总结方法，不要出现任何相似真题、参考真题、题号、年份、题干、选项、解析。\n");
        builder.append("要求：\n");
        builder.append("1. 如果用户题目没有完整选项，也要先判断考点，再给出补全后的分析思路。\n");
        builder.append("2. 不要把你的推理伪装成资料原文。\n");
        builder.append("3. 语言简洁、准确、适合直接展示给用户。\n\n");

        builder.append("用户题目：\n");
        builder.append(source.query).append("\n\n");

        if (source.sourceQuestion != null) {
            builder.append("题目详情：\n");
            builder.append(formatQuestion(source.sourceQuestion)).append("\n\n");
        }

        return builder.toString();
    }

    private List<SimilarQuestionItem> filterOutSourceQuestion(List<SimilarQuestionItem> similarQuestions, Long sourceQuestionId) {
        if (similarQuestions == null || similarQuestions.isEmpty()) {
            return List.of();
        }

        if (sourceQuestionId == null) {
            return similarQuestions;
        }

        List<SimilarQuestionItem> filtered = new java.util.ArrayList<>();
        for (SimilarQuestionItem item : similarQuestions) {
            if (item == null || item.getQuestionId() == null || sourceQuestionId.equals(item.getQuestionId())) {
                continue;
            }
            filtered.add(item);
        }
        return filtered;
    }

    private String formatQuestion(SimilarQuestionItem item) {
        StringBuilder builder = new StringBuilder();
        if (item.getYear() != null) {
            builder.append("年份：").append(item.getYear()).append('\n');
        }
        if (item.getSubject() != null) {
            builder.append("科目：").append(item.getSubject()).append('\n');
        }
        if (item.getQuestionType() != null) {
            builder.append("题型：").append(item.getQuestionType()).append('\n');
        }
        if (item.getQuestionTag() != null) {
            builder.append("标签：").append(item.getQuestionTag()).append('\n');
        }
        builder.append("题干：").append(nvl(item.getStem())).append('\n');
        if (item.getOptions() != null && !item.getOptions().isEmpty()) {
            builder.append("选项：\n");
            for (QuestionOptionView option : item.getOptions()) {
                builder.append(option.getOptionKey()).append("：")
                        .append(nvl(option.getOptionText()));
                if (option.isCorrect()) {
                    builder.append("（答案）");
                }
                builder.append('\n');
            }
        }
        if (item.getAnswer() != null) {
            builder.append("答案：").append(item.getAnswer()).append('\n');
        }
        if (item.getAnalysis() != null) {
            builder.append("解析：").append(item.getAnalysis()).append('\n');
        }
        return builder.toString().trim();
    }

    private int normalizeTopK(Integer topK) {
        if (topK == null || topK <= 0) {
            return MAX_TOP_K;
        }
        return Math.min(topK, MAX_TOP_K);
    }

    private String nvl(String text) {
        return text == null ? "" : text;
    }

    private static class ExplainSource {
        private final Long questionId;
        private final String query;
        private final SimilarQuestionItem sourceQuestion;

        private ExplainSource(Long questionId, String query, SimilarQuestionItem sourceQuestion) {
            this.questionId = questionId;
            this.query = query;
            this.sourceQuestion = sourceQuestion;
        }
    }
}
