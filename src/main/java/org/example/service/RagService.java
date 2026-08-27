package org.example.service;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.alibaba.dashscope.utils.Constants;
import io.reactivex.Flowable;
import org.example.dto.cache.StudyDocumentSearchCacheState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.example.dto.question.SimilarQuestionItem;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * RAG (Retrieval-Augmented Generation) 服务
 * 结合向量检索和大语言模型生成公考学习答案
 */
@Service
public class RagService {

    private static final Logger logger = LoggerFactory.getLogger(RagService.class);
    private static final Pattern QUESTION_STYLE_PATTERN = Pattern.compile(
            "(?m)^(\\s*[A-Da-dＡ-Ｄ][\\.、．:：\\)]\\s+.+|\\s*答案\\s*[:：].+|\\s*解析\\s*[:：].+|\\s*题干\\s*[:：].+)$");
    private static final Pattern QUESTION_WORD_PATTERN = Pattern.compile(
            "(是什么|怎么做|怎么判断|如何|为什么|区别|定义|概念|含义|表现|特点|典型|属于|不属于|选什么|哪一个|哪个)");

    @Autowired
    private HybridSearchService hybridSearchService;

    @Autowired
    private QuestionSimilarityService questionSimilarityService;

    @Autowired
    private StudyDocumentSearchCacheService studyDocumentSearchCacheService;

    @Value("${dashscope.api.key}")
    private String apiKey;

    @Value("${rag.top-k:3}")
    private int topK;

    @Value("${rag.model:qwen3-30b-a3b-thinking-2507}")
    private String model;

    private Generation generation;

    @PostConstruct
    public void init() {
        // 设置 API Key 和 Base URL
        Constants.apiKey = apiKey;
        Constants.baseHttpApiUrl = "https://dashscope.aliyuncs.com/api/v1";
        
        // 创建 Generation 实例
        generation = new Generation();
        
        logger.info("RAG 服务初始化完成，model: {}, topK: {}", model, topK);
    }

    /**
     * 流式处理用户问题（不带历史消息）
     * 
     * @param question 用户问题
     * @param callback 流式回调接口
     */
    public void queryStream(String question, StreamCallback callback) {
        queryStream(question, new ArrayList<>(), callback);
    }

    public String query(String question, List<Map<String, String>> history) {
        return query(question, history, null);
    }

    public String query(String question, List<Map<String, String>> history, String explicitMode) {
        try {
            logger.info("收到公考学习快速查询: {}", question);

            QueryMode queryMode = detectQueryMode(question, explicitMode);
            List<VectorSearchService.SearchResult> documentResults = searchStudyDocumentsCached(question, topK);
            List<SimilarQuestionItem> questionResults = searchQuestionSamplesIfNeeded(question, queryMode);

            String prompt = buildAdaptivePrompt(question, queryMode, documentResults, questionResults);
            return sanitizeChatAnswer(generateAnswer(prompt, history));
        } catch (Exception e) {
            logger.error("RAG 快速查询失败", e);
            throw new RuntimeException("RAG 查询失败: " + e.getMessage(), e);
        }
    }

    public String generateText(String prompt) {
        try {
            return generateAnswer(prompt, new ArrayList<>());
        } catch (Exception e) {
            logger.error("生成结构化文本失败", e);
            throw new RuntimeException("生成失败: " + e.getMessage(), e);
        }
    }

    /**
     * 流式处理用户问题（带历史消息）
     * 
     * @param question 用户问题
     * @param history 历史消息列表，格式：[{"role": "user", "content": "..."}, {"role": "assistant", "content": "..."}]
     * @param callback 流式回调接口
     */
    public void queryStream(String question, List<Map<String, String>> history, StreamCallback callback) {
        queryStream(question, history, null, callback);
    }

    public void queryStream(String question, List<Map<String, String>> history, String explicitMode, StreamCallback callback) {
        try {
            logger.info("收到公考学习流式查询: {}", question);

            QueryMode queryMode = detectQueryMode(question, explicitMode);
            List<VectorSearchService.SearchResult> searchResults = searchStudyDocumentsCached(question, topK);
            List<SimilarQuestionItem> questionResults = searchQuestionSamplesIfNeeded(question, queryMode);

            // 发送检索结果
            callback.onSearchResults(searchResults);

            String prompt = buildAdaptivePrompt(question, queryMode, searchResults, questionResults);
            generateAnswerStream(prompt, history, callback);

        } catch (Exception e) {
            logger.error("RAG 流式查询失败", e);
            callback.onError(e);
        }
    }

    private List<SimilarQuestionItem> searchQuestionSamplesIfNeeded(String question, QueryMode queryMode) {
        if (queryMode != QueryMode.QUESTION) {
            return new ArrayList<>();
        }
        return questionSimilarityService.searchSimilarQuestionItems(question, topK);
    }

    private List<VectorSearchService.SearchResult> searchStudyDocumentsCached(String question, int topK) {
        StudyDocumentSearchCacheState state = studyDocumentSearchCacheService.getOrLoad(question, topK, () -> {
            StudyDocumentSearchCacheState loaded = new StudyDocumentSearchCacheState();
            loaded.setQuery(question);
            loaded.setTopK(topK);
            loaded.setCachedAt(System.currentTimeMillis());
            loaded.getItems().addAll(hybridSearchService.searchStudyDocuments(question, topK));
            return loaded;
        });
        if (state == null || state.getItems() == null) {
            return new ArrayList<>();
        }
        return state.getItems();
    }

    private QueryMode detectQueryMode(String question) {
        return detectQueryMode(question, null);
    }

    private QueryMode detectQueryMode(String question, String explicitMode) {
        QueryMode parsed = parseExplicitMode(explicitMode);
        if (parsed != null) {
            return parsed;
        }

        if (question == null) {
            return QueryMode.CONCEPT;
        }

        if (QUESTION_STYLE_PATTERN.matcher(question).find()) {
            return QueryMode.QUESTION;
        }

        if (QUESTION_WORD_PATTERN.matcher(question).find()) {
            return QueryMode.CONCEPT;
        }

        return question.length() > 60 ? QueryMode.QUESTION : QueryMode.CONCEPT;
    }

    private QueryMode parseExplicitMode(String explicitMode) {
        if (explicitMode == null || explicitMode.isBlank()) {
            return null;
        }

        String normalized = explicitMode.trim().toLowerCase();
        if ("question".equals(normalized) || "题目".equals(normalized)) {
            return QueryMode.QUESTION;
        }
        if ("concept".equals(normalized) || "概念".equals(normalized)) {
            return QueryMode.CONCEPT;
        }
        return null;
    }

    private String buildAdaptivePrompt(String question,
                                       QueryMode queryMode,
                                       List<VectorSearchService.SearchResult> documentResults,
                                       List<SimilarQuestionItem> questionResults) {
        String documentContext = buildDocumentContext(documentResults);
        String questionContext = buildQuestionContext(questionResults);

        if (queryMode == QueryMode.CONCEPT) {
            return String.format(
                    "你是一个专业的公务员考试学习助手。用户当前选择的是概念/资料问答模式。\n\n" +
                    "请先判断用户真实意图，再回答用户原问题：\n" +
                    "1. 如果用户问定义、概念、区别、特点，就按概念讲解回答，说明定义、判断要点和备考记忆点。\n" +
                    "2. 如果用户问某年某地考试难度、备考评价、趋势对比、日常咨询，就直接围绕这个具体问题回答，不要把它改写成抽象概念的定义。\n" +
                    "3. 如果知识库没有足够直接材料，要明确说明“当前资料不足以给出确定结论”，再给出谨慎的备考视角分析。\n\n" +
                    "用户问题：%s\n\n" +
                    "知识库参考资料：\n%s\n\n" +
                    "输出要求：\n" +
                    "- 优先回答用户真正问的内容，不要生硬套“定义/典型表现/判断要点”模板。\n" +
                    "- 参考资料不相关时不要硬用，也不要把推测说成资料原文或官方结论。\n" +
                    "- 不要输出相似真题、参考真题、题目列表或 AI 原创练习题。\n" +
                    "- 语气自然，适合公考备考。",
                    question, documentContext
            );
        }

        return String.format(
                "你是一个专业的公务员考试学习助手。用户上传或输入的是一道题目。\n\n" +
                "请只输出这道题的解析本身，使用 Markdown 小标题分段：\n" +
                "1. 先拆解用户这道题，解释它考什么、题眼在哪、怎么判断。\n" +
                "2. 最后给出总结，提炼做题方法和易错点。\n\n" +
                "用户题目：%s\n\n" +
                "知识库参考资料：\n%s\n\n" +
                    "内部样本（仅供你理解，不要在输出中复述题干、选项、答案、解析，也不要单独列出题目列表）：\n%s\n\n" +
                "输出要求：\n" +
                "- 先讲用户题目本身，不要直接跳到结论。\n" +
                "- 如果用户给的是完整题目，就结合选项判断；如果只是概念式问题，也要说明它更接近哪一类考点。\n" +
                "- 不要输出相似真题、参考真题、题目列表或 AI 原创练习题。\n" +
                "- 语气自然、实用，适合公考训练。",
                question, documentContext, questionContext
        );
    }

    private String buildDocumentContext(List<VectorSearchService.SearchResult> searchResults) {
        if (searchResults == null || searchResults.isEmpty()) {
            return "（未检索到足够相关的资料）";
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < searchResults.size(); i++) {
            VectorSearchService.SearchResult result = searchResults.get(i);
            context.append("【资料 ").append(i + 1).append("】\n");
            context.append(result.getContent()).append("\n\n");
        }
        return context.toString();
    }

    private String buildQuestionContext(List<SimilarQuestionItem> questionResults) {
        if (questionResults == null || questionResults.isEmpty()) {
            return "（未检索到真题样本）";
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < questionResults.size(); i++) {
            SimilarQuestionItem item = questionResults.get(i);
            context.append("【内部样本 ").append(i + 1).append("】\n");
            if (item.getYear() != null) {
                context.append("年份：").append(item.getYear()).append('\n');
            }
            if (item.getQuestionTag() != null) {
                context.append("标签：").append(item.getQuestionTag()).append('\n');
            }
            context.append("题干：").append(nvl(item.getStem())).append('\n');
            if (item.getOptions() != null && !item.getOptions().isEmpty()) {
                context.append("选项：\n");
                for (org.example.dto.question.QuestionOptionView option : item.getOptions()) {
                    context.append(option.getOptionKey()).append("：")
                            .append(nvl(option.getOptionText()));
                    if (option.isCorrect()) {
                        context.append("（答案）");
                    }
                    context.append('\n');
                }
            }
            if (item.getAnswer() != null) {
                context.append("答案：").append(item.getAnswer()).append('\n');
            }
            if (item.getAnalysis() != null) {
                context.append("解析：").append(item.getAnalysis()).append('\n');
            }
            if (item.getScore() != null) {
                context.append("相关度分数：").append(item.getScore()).append('\n');
            }
            context.append('\n');
        }
        return context.toString();
    }

    private String sanitizeChatAnswer(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }

        String normalized = content.replace("\r\n", "\n").replace('\r', '\n').trim();
        String[] lines = normalized.split("\n", -1);
        StringBuilder builder = new StringBuilder();
        boolean skipping = false;
        int skipHeadingLevel = -1;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            java.util.regex.Matcher headingMatcher = java.util.regex.Pattern.compile("^(#{1,6})\\s*(.+?)\\s*$").matcher(trimmed);

            if (skipping) {
                if (headingMatcher.matches()) {
                    int level = headingMatcher.group(1).length();
                    if (level <= skipHeadingLevel) {
                        skipping = false;
                        skipHeadingLevel = -1;
                        i--;
                    }
                }
                continue;
            }

            if (headingMatcher.matches()) {
                String title = headingMatcher.group(2);
                if (containsBlockedChatKeyword(title)) {
                    skipping = true;
                    skipHeadingLevel = headingMatcher.group(1).length();
                    continue;
                }
            }

            if (containsBlockedChatKeyword(trimmed)) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
        }

        return builder.toString().trim();
    }

    private boolean containsBlockedChatKeyword(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return text.contains("相似真题")
                || text.contains("参考真题")
                || text.contains("真题列表")
                || text.contains("命中的真题")
                || text.contains("真题清单")
                || text.contains("真题展示")
                || text.contains("AI原创练习题")
                || text.contains("原创练习题")
                || text.contains("补充真题")
                || text.contains("参考练习题")
                || text.contains("练习题列表");
    }

    private String nvl(String text) {
        return text == null ? "" : text;
    }

    private String generateAnswer(String prompt, List<Map<String, String>> history)
            throws NoApiKeyException, ApiException, InputRequiredException {
        List<Message> messages = new ArrayList<>();

        for (Map<String, String> historyMsg : history) {
            String role = historyMsg.get("role");
            String content = historyMsg.get("content");

            if ("user".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.USER.getValue())
                        .content(content)
                        .build());
            } else if ("assistant".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.ASSISTANT.getValue())
                        .content(content)
                        .build());
            }
        }

        messages.add(Message.builder()
                .role(Role.USER.getValue())
                .content(prompt)
                .build());

        GenerationParam param = GenerationParam.builder()
                .apiKey(apiKey)
                .model(model)
                .resultFormat("message")
                .messages(messages)
                .build();

        GenerationResult result = generation.call(param);
        if (result == null
                || result.getOutput() == null
                || result.getOutput().getChoices() == null
                || result.getOutput().getChoices().isEmpty()
                || result.getOutput().getChoices().get(0).getMessage() == null) {
            throw new RuntimeException("AI 模型返回空结果");
        }

        String content = result.getOutput().getChoices().get(0).getMessage().getContent();
        if (content == null || content.isBlank()) {
            throw new RuntimeException("AI 模型返回空内容");
        }
        return content;
    }

    /**
     * 生成答案（流式）
     * 
     * @param prompt 当前问题的提示词
     * @param history 历史消息列表
     * @param callback 流式回调接口
     */
    private void generateAnswerStream(String prompt, List<Map<String, String>> history, StreamCallback callback) 
            throws NoApiKeyException, ApiException, InputRequiredException {
        
        // 构建消息列表：历史消息 + 当前问题
        List<Message> messages = new ArrayList<>();
        
        // 添加历史消息
        for (Map<String, String> historyMsg : history) {
            String role = historyMsg.get("role");
            String content = historyMsg.get("content");
            
            if ("user".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.USER.getValue())
                        .content(content)
                        .build());
            } else if ("assistant".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.ASSISTANT.getValue())
                        .content(content)
                        .build());
            }
        }
        
        // 添加当前用户问题
        Message userMsg = Message.builder()
                .role(Role.USER.getValue())
                .content(prompt)
                .build();
        messages.add(userMsg);
        
        logger.debug("发送给AI模型的消息数量: {}（包含 {} 条历史消息）", 
            messages.size(), history.size());

        GenerationParam param = GenerationParam.builder()
                .apiKey(apiKey)
                .model(model)
                .incrementalOutput(true)
                .resultFormat("message")
                .messages(messages)
                .build();

        logger.info("开始调用AI模型流式接口...");
        
        Flowable<GenerationResult> result = generation.streamCall(param);
        
        StringBuilder reasoningContent = new StringBuilder();
        StringBuilder finalContent = new StringBuilder();
        
        logger.info("开始接收AI模型流式响应...");

        result.blockingForEach(message -> {
            if (message.getOutput() != null && 
                message.getOutput().getChoices() != null && 
                !message.getOutput().getChoices().isEmpty()) {
                
                // 获取消息内容
                // 注意：qwen3-30b-a3b-thinking-2507 模型会在 content 中返回完整内容
                // reasoning 部分可能需要通过特殊方式提取或者直接包含在 content 中
                String content = message.getOutput().getChoices().get(0).getMessage().getContent();

                if (content != null && !content.isEmpty()) {
                    logger.debug("收到AI模型内容块: {}", content);
                    
                    // 对于 thinking 模型，content 可能包含思考过程和最终答案
                    // 这里我们将所有内容都作为答案返回
                    finalContent.append(content);
                    callback.onContentChunk(content);
                    
                    logger.debug("已调用 onContentChunk 回调");
                } else {
                    logger.debug("收到空内容块，跳过");
                }
            }
        });
        
        logger.info("AI模型流式响应完成，总内容长度: {}", finalContent.length());

        callback.onComplete(finalContent.toString(), reasoningContent.toString());
        logger.info("已调用 onComplete 回调");
    }

    /**
     * 流式回调接口
     */
    public interface StreamCallback {
        void onSearchResults(List<VectorSearchService.SearchResult> results);
        void onReasoningChunk(String chunk);
        void onContentChunk(String chunk);
        void onComplete(String fullContent, String fullReasoning);
        void onError(Exception e);
    }

    private enum QueryMode {
        CONCEPT,
        QUESTION
    }
}
