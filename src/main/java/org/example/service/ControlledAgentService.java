package org.example.service;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.agent.tool.ControlledStudyTools;
import org.example.dto.agent.ControlledAgentRequest;
import org.example.dto.agent.ControlledAgentResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class ControlledAgentService {

    private final ChatService chatService;
    private final HybridSearchService hybridSearchService;
    private final QuestionSimilarityService questionSimilarityService;
    private final QuestionPracticeService questionPracticeService;
    private final LearningDashboardService learningDashboardService;
    private final ObjectMapper objectMapper;
    private final Executor agentExecutor;
    private final Semaphore concurrencyGuard;

    @Value("${agent.controlled.max-tool-calls:4}")
    private int maxToolCalls;

    @Value("${agent.controlled.timeout-seconds:90}")
    private int timeoutSeconds;

    public ControlledAgentService(ChatService chatService,
                                  HybridSearchService hybridSearchService,
                                  QuestionSimilarityService questionSimilarityService,
                                  QuestionPracticeService questionPracticeService,
                                  LearningDashboardService learningDashboardService,
                                  ObjectMapper objectMapper,
                                  @Qualifier("agentExecutor") Executor agentExecutor,
                                  @Value("${agent.controlled.max-concurrency:4}") int maxConcurrency) {
        this.chatService = chatService;
        this.hybridSearchService = hybridSearchService;
        this.questionSimilarityService = questionSimilarityService;
        this.questionPracticeService = questionPracticeService;
        this.learningDashboardService = learningDashboardService;
        this.objectMapper = objectMapper;
        this.agentExecutor = agentExecutor;
        this.concurrencyGuard = new Semaphore(Math.max(maxConcurrency, 1));
    }

    public ControlledAgentResponse execute(ControlledAgentRequest request) {
        validate(request);
        if (!concurrencyGuard.tryAcquire()) {
            throw new IllegalStateException("Agent 当前任务较多，请稍后重试");
        }

        long startedAt = System.currentTimeMillis();
        ControlledStudyTools tools = new ControlledStudyTools(
                hybridSearchService,
                questionSimilarityService,
                questionPracticeService,
                learningDashboardService,
                objectMapper,
                request.getUserId(),
                maxToolCalls
        );

        CompletableFuture<String> future = null;
        try {
            String systemPrompt = buildControlledPrompt(request.getHistory());
            DashScopeApi api = chatService.createDashScopeApi();
            DashScopeChatModel model = chatService.createChatModel(api, 0.2D, 2500, 0.8D);
            ReactAgent agent = chatService.createControlledReactAgent(
                    model, systemPrompt, new Object[]{tools});

            future = CompletableFuture.supplyAsync(() -> {
                try {
                    return chatService.executeChat(agent, request.getQuestion());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }, agentExecutor);

            String answer;
            try {
                answer = future.get(Math.max(timeoutSeconds, 10), TimeUnit.SECONDS);
            } catch (Exception e) {
                future.cancel(true);
                throw new IllegalStateException("Agent 执行超时或失败: " + rootMessage(e), e);
            }

            ControlledAgentResponse response = new ControlledAgentResponse();
            response.setAnswer(answer);
            response.setToolCallCount(tools.getCallCount());
            response.setToolTrace(tools.getTraces());
            response.setElapsedMs(System.currentTimeMillis() - startedAt);
            return response;
        } finally {
            // 超时只会取消 Future，不保证底层 HTTP 调用立刻中断；等任务真正结束后再释放并发配额。
            if (future == null) {
                concurrencyGuard.release();
            } else {
                future.whenComplete((ignored, error) -> concurrencyGuard.release());
            }
        }
    }

    private String buildControlledPrompt(List<Map<String, String>> history) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个专业的公务员考试学习 Agent，擅长资料问答、真题检索、练习规划和学习画像分析。\n");
        if (history != null && !history.isEmpty()) {
            prompt.append("\n--- 对话历史 ---\n");
            for (Map<String, String> message : history) {
                if (message == null || message.get("content") == null) {
                    continue;
                }
                prompt.append("assistant".equals(message.get("role")) ? "助手: " : "用户: ")
                        .append(message.get("content")).append('\n');
            }
            prompt.append("--- 对话历史结束 ---\n");
        }
        prompt.append("\n你运行在受控工具模式，必须遵守以下规则：\n");
        prompt.append("1. 最多调用 ").append(Math.max(maxToolCalls, 1)).append(" 次工具，获得足够信息后立即回答。\n");
        prompt.append("2. 概念资料只能调用 searchStudyDocuments；真题只能调用 searchRealQuestions。\n");
        prompt.append("3. searchRealQuestions 返回的才是题库真题，不得自行补充、改写或伪造真题。\n");
        prompt.append("4. 只有用户明确要求生成练习时才能调用 generateSimilarPractice。\n");
        prompt.append("5. AI生成题只供练习，不得描述为真题，也不得混入真题检索结果。\n");
        prompt.append("6. 工具没有结果时明确说明未命中，不得为了凑数量编造内容。\n");
        prompt.append("7. 不要向用户暴露内部 score、sourceType、元数据或工具参数。\n");
        return prompt.toString();
    }

    private void validate(ControlledAgentRequest request) {
        if (request == null || request.getQuestion() == null || request.getQuestion().isBlank()) {
            throw new IllegalArgumentException("Agent 问题不能为空");
        }
    }

    private String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
