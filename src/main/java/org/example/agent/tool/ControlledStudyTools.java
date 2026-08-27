package org.example.agent.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.dto.agent.AgentToolTrace;
import org.example.dto.practice.PracticeGenerateRequest;
import org.example.service.HybridSearchService;
import org.example.service.LearningDashboardService;
import org.example.service.QuestionPracticeService;
import org.example.service.QuestionSimilarityService;
import org.example.service.VectorSearchService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public class ControlledStudyTools {

    private final HybridSearchService hybridSearchService;
    private final QuestionSimilarityService questionSimilarityService;
    private final QuestionPracticeService questionPracticeService;
    private final LearningDashboardService learningDashboardService;
    private final ObjectMapper objectMapper;
    private final Long userId;
    private final int maxToolCalls;
    private final AtomicInteger callCount = new AtomicInteger();
    private final List<AgentToolTrace> traces = new CopyOnWriteArrayList<>();

    public ControlledStudyTools(HybridSearchService hybridSearchService,
                                QuestionSimilarityService questionSimilarityService,
                                QuestionPracticeService questionPracticeService,
                                LearningDashboardService learningDashboardService,
                                ObjectMapper objectMapper,
                                Long userId,
                                int maxToolCalls) {
        this.hybridSearchService = hybridSearchService;
        this.questionSimilarityService = questionSimilarityService;
        this.questionPracticeService = questionPracticeService;
        this.learningDashboardService = learningDashboardService;
        this.objectMapper = objectMapper;
        this.userId = userId == null || userId <= 0 ? 1L : userId;
        this.maxToolCalls = Math.max(maxToolCalls, 1);
    }

    @Tool(description = "检索用户上传的公考讲义和概念资料。只用于资料问答，不返回真题或AI生成题。")
    public String searchStudyDocuments(
            @ToolParam(description = "需要检索的公考知识点或问题") String query) {
        return execute("searchStudyDocuments", () -> {
            List<Map<String, Object>> safeResults = new ArrayList<>();
            for (VectorSearchService.SearchResult result : hybridSearchService.searchStudyDocuments(query, 5)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("content", result.getContent());
                item.put("metadata", result.getMetadata());
                safeResults.add(item);
            }
            return safeResults;
        });
    }

    @Tool(description = "检索题库中用户真实上传的公考真题。该工具绝不会返回AI生成题。")
    public String searchRealQuestions(
            @ToolParam(description = "题干、考点或需要查找的相似题描述") String query) {
        return execute("searchRealQuestions", () ->
                questionSimilarityService.searchSimilarQuestionItems(query, 5));
    }

    @Tool(description = "查询当前用户最近5次练习的正确率、薄弱科目、错题类型和复习建议。")
    public String getLearningDashboard() {
        return execute("getLearningDashboard", () -> learningDashboardService.getDashboard(userId));
    }

    @Tool(description = "只有用户明确要求生成练习题时才能调用。根据指定题目生成1到5道AI同类练习题，生成题仅供练习，不进入真题检索。")
    public String generateSimilarPractice(
            @ToolParam(description = "题库中的来源题ID，不知道时传空") Long questionId,
            @ToolParam(description = "用户输入的来源题或考点，已有题目ID时可传空") String questionText,
            @ToolParam(description = "生成数量，范围1到5") Integer count) {
        return execute("generateSimilarPractice", () -> {
            PracticeGenerateRequest request = new PracticeGenerateRequest();
            request.setQuestionId(questionId);
            request.setQuestionText(questionText);
            request.setCount(Math.min(Math.max(count == null ? 3 : count, 1), 5));
            request.setUserId(userId);
            return questionPracticeService.generatePracticeQuestions(request);
        });
    }

    public int getCallCount() {
        return callCount.get();
    }

    public List<AgentToolTrace> getTraces() {
        return new ArrayList<>(traces);
    }

    private String execute(String toolName, Supplier<Object> action) {
        int current = callCount.incrementAndGet();
        if (current > maxToolCalls) {
            callCount.decrementAndGet();
            throw new IllegalStateException("本次 Agent 工具调用已达到上限 " + maxToolCalls);
        }

        long startedAt = System.currentTimeMillis();
        try {
            Object result = action.get();
            String json = objectMapper.writeValueAsString(result);
            traces.add(new AgentToolTrace(toolName, startedAt,
                    System.currentTimeMillis() - startedAt, true, summarize(json)));
            return json;
        } catch (Exception e) {
            traces.add(new AgentToolTrace(toolName, startedAt,
                    System.currentTimeMillis() - startedAt, false, summarize(e.getMessage())));
            throw new IllegalStateException(toolName + " 执行失败: " + e.getMessage(), e);
        }
    }

    private String summarize(String value) {
        if (value == null) {
            return "";
        }
        String compact = value.replaceAll("\\s+", " ").trim();
        return compact.length() <= 160 ? compact : compact.substring(0, 160) + "...";
    }
}
