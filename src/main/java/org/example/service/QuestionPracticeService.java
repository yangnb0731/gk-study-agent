package org.example.service;

import org.example.dto.practice.PracticeAnswerItem;
import org.example.dto.practice.PracticeAnswerResultItem;
import org.example.dto.practice.PracticeGenerateRequest;
import org.example.dto.practice.PracticeGenerateResponse;
import org.example.dto.practice.PracticeOptionView;
import org.example.dto.practice.PracticeQuestionView;
import org.example.dto.practice.PracticeSessionRestoreResponse;
import org.example.dto.practice.PracticeSubmitRequest;
import org.example.dto.practice.PracticeSubmitResponse;
import org.example.dto.cache.PracticeSessionCacheState;
import org.example.dto.question.QuestionImportDefaults;
import org.example.dto.question.QuestionImportResult;
import org.example.dto.question.SimilarQuestionItem;
import org.example.entity.GkPracticeAnswer;
import org.example.entity.GkPracticeSession;
import org.example.entity.GkQuestion;
import org.example.entity.GkQuestionOption;
import org.example.mapper.GkPracticeAnswerMapper;
import org.example.mapper.GkPracticeSessionMapper;
import org.example.mapper.GkPracticeSessionQuestionMapper;
import org.example.mapper.GkQuestionMapper;
import org.example.mapper.GkQuestionOptionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
public class QuestionPracticeService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionPracticeService.class);
    private static final String SESSION_TYPE_AI_PRACTICE = "ai_practice";
    private static final String SESSION_STATUS_ONGOING = "ongoing";
    private static final String SESSION_STATUS_COMPLETED = "completed";

    @Autowired
    private RagService ragService;

    @Autowired
    private QuestionBankService questionBankService;

    @Autowired
    private QuestionSimilarityService questionSimilarityService;

    @Autowired
    private UserProfileService userProfileService;

    @Autowired
    private PracticeSessionCacheService practiceSessionCacheService;

    @Autowired
    private GkPracticeSessionMapper practiceSessionMapper;

    @Autowired
    private GkPracticeAnswerMapper practiceAnswerMapper;

    @Autowired
    private GkQuestionMapper questionMapper;

    @Autowired
    private GkQuestionOptionMapper questionOptionMapper;

    @Autowired
    private GkPracticeSessionQuestionMapper practiceSessionQuestionMapper;

    @Transactional(rollbackFor = Exception.class)
    public PracticeGenerateResponse generatePracticeQuestions(PracticeGenerateRequest request) {
        PracticeGenerateRequest effectiveRequest = request == null ? new PracticeGenerateRequest() : request;
        int count = normalizeCount(effectiveRequest.getCount());

        PracticeSource source = resolvePracticeSource(effectiveRequest);
        Long sessionId = createSession(effectiveRequest.getUserId(), SESSION_TYPE_AI_PRACTICE);

        String markdown = buildPracticeMarkdown(source, count);
        QuestionImportDefaults defaults = buildDefaults(source);
        QuestionImportResult importResult = new QuestionImportResult();
        questionBankService.importMarkdown(markdown, defaults, importResult);

        PracticeGenerateResponse response = new PracticeGenerateResponse();
        response.setSessionId(sessionId);
        response.setSessionType(SESSION_TYPE_AI_PRACTICE);
        response.setSourceText(source.sourceText);

        List<Long> sessionQuestionIds = new ArrayList<>();
        for (var item : importResult.getItems()) {
            if (item == null || !item.isSuccess() || item.getQuestionId() == null) {
                continue;
            }
            SimilarQuestionItem question = questionSimilarityService.getQuestionDetail(item.getQuestionId());
            if (question != null) {
                response.getQuestions().add(toPracticeQuestionView(question));
                sessionQuestionIds.add(question.getQuestionId());
            }
        }

        if (response.getQuestions().isEmpty()) {
            throw new IllegalStateException("AI 生成题目为空");
        }

        practiceSessionCacheService.saveGeneratedSession(
                sessionId,
                effectiveRequest.getUserId() == null ? 1L : effectiveRequest.getUserId(),
                SESSION_TYPE_AI_PRACTICE,
                source.sourceText,
                sessionQuestionIds
        );
        saveSessionQuestions(sessionId, sessionQuestionIds);

        logger.info("AI 练习题生成完成, sessionId={}, count={}", sessionId, response.getQuestions().size());
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public PracticeSubmitResponse submitAnswers(PracticeSubmitRequest request) {
        if (request == null || request.getSessionId() == null) {
            throw new IllegalArgumentException("练习会话ID不能为空");
        }

        GkPracticeSession session = practiceSessionMapper.selectById(request.getSessionId());
        if (session == null) {
            throw new IllegalArgumentException("练习会话不存在");
        }
        if (!SESSION_STATUS_ONGOING.equals(session.getStatus())) {
            throw new IllegalArgumentException("练习会话已结束，不能重复提交");
        }

        List<PracticeAnswerItem> answers = request.getAnswers() == null ? List.of() : request.getAnswers();
        if (answers.isEmpty()) {
            throw new IllegalArgumentException("答案不能为空");
        }
        Set<Long> submittedQuestionIds = new HashSet<>();
        for (PracticeAnswerItem answerItem : answers) {
            if (answerItem == null || answerItem.getQuestionId() == null) {
                throw new IllegalArgumentException("答案中存在无效题目");
            }
            if (!submittedQuestionIds.add(answerItem.getQuestionId())) {
                throw new IllegalArgumentException("同一道题不能重复提交: " + answerItem.getQuestionId());
            }
        }
        PracticeSubmitResponse response = new PracticeSubmitResponse();
        response.setSessionId(request.getSessionId());
        response.setTotalCount(answers.size());

        int correctCount = 0;
        int wrongCount = 0;

        for (PracticeAnswerItem answerItem : answers) {
            if (answerItem == null || answerItem.getQuestionId() == null) {
                continue;
            }
            if (normalizeAnswer(answerItem.getUserAnswer()).isBlank()) {
                throw new IllegalArgumentException("存在未作答题目，请先选完答案");
            }

            if (practiceSessionQuestionMapper.countBySessionAndQuestion(
                    request.getSessionId(), answerItem.getQuestionId()) == 0) {
                throw new IllegalArgumentException("题目不属于当前练习会话: " + answerItem.getQuestionId());
            }
            PracticeAnswerResultItem resultItem = evaluateAnswer(request.getSessionId(), answerItem);
            response.getResults().add(resultItem);
            if (resultItem.isCorrect()) {
                correctCount++;
            } else {
                wrongCount++;
            }
        }

        response.setCorrectCount(correctCount);
        response.setWrongCount(wrongCount);
        response.setFinishedAt(LocalDateTime.now());

        practiceSessionMapper.updateStatusAndFinishedAt(
                request.getSessionId(),
                SESSION_STATUS_COMPLETED,
                response.getFinishedAt()
        );

        practiceSessionCacheService.saveSubmittedAnswers(
                request.getSessionId(),
                session.getUserId(),
                SESSION_STATUS_COMPLETED,
                answers
        );

        userProfileService.refreshProfile(session.getUserId());

        logger.info("练习提交完成, sessionId={}, correct={}, wrong={}", request.getSessionId(), correctCount, wrongCount);
        return response;
    }

    public PracticeSessionRestoreResponse restoreSession(Long sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("练习会话ID不能为空");
        }

        PracticeSessionCacheState state = practiceSessionCacheService.load(sessionId);
        if (state == null) {
            return null;
        }

        PracticeSessionRestoreResponse response = new PracticeSessionRestoreResponse();
        response.setSessionId(state.getSessionId());
        response.setUserId(state.getUserId());
        response.setSessionType(state.getSessionType());
        response.setStatus(state.getStatus());
        response.setSourceText(state.getSourceText());
        response.setCreatedAt(state.getCreatedAt());
        response.setUpdatedAt(state.getUpdatedAt());
        if (state.getAnswers() != null) {
            response.getAnswers().putAll(state.getAnswers());
        }

        List<Long> persistedQuestionIds = practiceSessionQuestionMapper.selectQuestionIdsBySessionId(sessionId);
        List<Long> questionIds = persistedQuestionIds == null || persistedQuestionIds.isEmpty()
                ? state.getQuestionIds() : persistedQuestionIds;
        if (questionIds != null) {
            for (Long questionId : questionIds) {
                SimilarQuestionItem question = questionSimilarityService.getQuestionDetail(questionId);
                if (question != null) {
                    response.getQuestions().add(toPracticeQuestionView(question));
                }
            }
        }
        return response;
    }

    public void saveDraftAnswers(Long sessionId, PracticeSubmitRequest request) {
        if (sessionId == null) {
            throw new IllegalArgumentException("练习会话ID不能为空");
        }

        GkPracticeSession session = practiceSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("练习会话不存在");
        }
        if (!SESSION_STATUS_ONGOING.equals(session.getStatus())) {
            return;
        }

        List<PracticeAnswerItem> answers = request == null || request.getAnswers() == null
                ? List.of()
                : request.getAnswers();
        practiceSessionCacheService.saveSubmittedAnswers(
                sessionId,
                session.getUserId(),
                SESSION_STATUS_ONGOING,
                answers
        );
    }

    private PracticeAnswerResultItem evaluateAnswer(Long sessionId, PracticeAnswerItem answerItem) {
        GkQuestion question = questionMapper.selectById(answerItem.getQuestionId());
        if (question == null) {
            throw new IllegalArgumentException("题目不存在: " + answerItem.getQuestionId());
        }

        List<GkQuestionOption> options = questionOptionMapper.selectByQuestionId(question.getId());
        String correctAnswer = resolveCorrectAnswer(options);
        String userAnswer = normalizeAnswer(answerItem.getUserAnswer());
        boolean correct = isCorrectAnswer(userAnswer, correctAnswer);

        String feedback = buildFeedback(question, options, userAnswer, correctAnswer, correct);

        GkPracticeAnswer practiceAnswer = new GkPracticeAnswer();
        practiceAnswer.setSessionId(sessionId);
        practiceAnswer.setQuestionId(question.getId());
        practiceAnswer.setUserAnswer(userAnswer);
        practiceAnswer.setIsCorrect(correct ? 1 : 0);
        practiceAnswer.setAnswerSeconds(answerItem.getAnswerSeconds());
        practiceAnswer.setAiFeedback(feedback);
        practiceAnswerMapper.insert(practiceAnswer);

        PracticeAnswerResultItem resultItem = new PracticeAnswerResultItem();
        resultItem.setQuestionId(question.getId());
        resultItem.setUserAnswer(userAnswer);
        resultItem.setCorrectAnswer(correctAnswer);
        resultItem.setCorrect(correct);
        resultItem.setAnswerSeconds(answerItem.getAnswerSeconds());
        resultItem.setAiFeedback(feedback);
        return resultItem;
    }

    private Long createSession(Long userId, String sessionType) {
        GkPracticeSession session = new GkPracticeSession();
        session.setUserId(userId == null ? 1L : userId);
        session.setSessionType(sessionType);
        session.setStatus(SESSION_STATUS_ONGOING);
        practiceSessionMapper.insert(session);
        if (session.getId() == null) {
            throw new IllegalStateException("练习会话创建失败");
        }
        return session.getId();
    }

    private void saveSessionQuestions(Long sessionId, List<Long> questionIds) {
        if (sessionId == null || questionIds == null || questionIds.isEmpty()) {
            throw new IllegalStateException("练习题目为空");
        }
        List<org.example.entity.GkPracticeSessionQuestion> items = new ArrayList<>();
        for (int i = 0; i < questionIds.size(); i++) {
            Long questionId = questionIds.get(i);
            if (questionId == null || items.stream().anyMatch(item -> questionId.equals(item.getQuestionId()))) {
                throw new IllegalStateException("练习题目存在重复或无效ID");
            }
            org.example.entity.GkPracticeSessionQuestion item = new org.example.entity.GkPracticeSessionQuestion();
            item.setSessionId(sessionId);
            item.setQuestionId(questionId);
            item.setQuestionNo(i);
            items.add(item);
        }
        practiceSessionQuestionMapper.insertBatch(items);
    }

    private PracticeQuestionView toPracticeQuestionView(SimilarQuestionItem question) {
        PracticeQuestionView view = new PracticeQuestionView();
        view.setQuestionId(question.getQuestionId());
        view.setSubject(question.getSubject());
        view.setQuestionType(question.getQuestionType());
        view.setYear(question.getYear());
        view.setQuestionTag(question.getQuestionTag());
        view.setDifficulty(question.getDifficulty());
        view.setStem(question.getStem());
        if (question.getOptions() != null) {
            for (var option : question.getOptions()) {
                PracticeOptionView optionView = new PracticeOptionView();
                optionView.setOptionKey(option.getOptionKey());
                optionView.setOptionText(option.getOptionText());
                optionView.setSortOrder(option.getSortOrder());
                view.getOptions().add(optionView);
            }
        }
        return view;
    }

    private PracticeSource resolvePracticeSource(PracticeGenerateRequest request) {
        if (request.getQuestionId() != null) {
            SimilarQuestionItem question = questionSimilarityService.getQuestionDetail(request.getQuestionId());
            if (question != null) {
                return new PracticeSource(buildSourceText(question), question);
            }
        }

        String text = request.getQuestionText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("请输入一道题目或题干");
        }
        return new PracticeSource(text.trim(), null);
    }

    private String buildPracticeMarkdown(PracticeSource source, int count) {
        String prompt = String.format(
                "你是公考教研老师，请根据下面的题目或题干，生成 %d 道同考点、同题型的 A/B/C/D 单选题。\n" +
                "要求：\n" +
                "1. 严格只输出 Markdown，不要输出解释性前言，不要使用代码块。\n" +
                "2. 使用如下格式：\n" +
                "---\n" +
                "sourceType: ai_generated\n" +
                "subject: 行测\n" +
                "questionType: 选择题\n" +
                "questionTag: AI同类题\n" +
                "difficulty: 3\n" +
                "---\n" +
                "## 第1题\n" +
                "题干：...\n" +
                "A. ...\n" +
                "B. ...\n" +
                "C. ...\n" +
                "D. ...\n" +
                "答案：A\n" +
                "解析：...\n" +
                "3. 不要照抄原题，要生成可训练的新题。\n" +
                "4. 题目数量必须是 %d 道。\n\n" +
                "原题信息：\n%s",
                count,
                count,
                source.sourceText
        );

        String generated = ragService.generateText(prompt);
        String sanitized = forceAiFrontMatter(sanitizeMarkdown(generated), source);
        if (sanitized.isBlank()) {
            throw new IllegalStateException("AI 未生成有效题目");
        }
        return sanitized;
    }

    private QuestionImportDefaults buildDefaults(PracticeSource source) {
        QuestionImportDefaults defaults = new QuestionImportDefaults();
        defaults.setSourceType("ai_generated");
        defaults.setSubject(resolveSubject(source.question));
        defaults.setQuestionType(resolveQuestionType(source.question));
        defaults.setQuestionTag("AI同类题");
        defaults.setDifficulty(resolveDifficulty(source.question));
        return defaults;
    }

    private String buildSourceText(SimilarQuestionItem question) {
        StringBuilder builder = new StringBuilder();
        builder.append("题干：").append(nvl(question.getStem())).append('\n');
        if (question.getOptions() != null && !question.getOptions().isEmpty()) {
            builder.append("选项：\n");
            for (var option : question.getOptions()) {
                builder.append(option.getOptionKey()).append("：")
                        .append(nvl(option.getOptionText())).append('\n');
            }
        }
        return builder.toString().trim();
    }

    private String resolveSubject(SimilarQuestionItem question) {
        if (question != null && question.getSubject() != null && !question.getSubject().isBlank()) {
            return question.getSubject();
        }
        return "行测";
    }

    private String resolveQuestionType(SimilarQuestionItem question) {
        if (question != null && question.getQuestionType() != null && !question.getQuestionType().isBlank()) {
            return question.getQuestionType();
        }
        return "选择题";
    }

    private Integer resolveDifficulty(SimilarQuestionItem question) {
        if (question != null && question.getDifficulty() != null) {
            return question.getDifficulty();
        }
        return 3;
    }

    private String sanitizeMarkdown(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replace("```markdown", "").replace("```", "").trim();
        int firstFrontMatter = cleaned.indexOf("---");
        if (firstFrontMatter > 0) {
            cleaned = cleaned.substring(firstFrontMatter);
        }
        return cleaned.trim();
    }

    private String forceAiFrontMatter(String markdown, PracticeSource source) {
        String body = removeLeadingFrontMatter(markdown);
        if (body.isBlank()) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        builder.append("---\n");
        builder.append("sourceType: ai_generated\n");
        builder.append("subject: ").append(resolveSubject(source.question)).append('\n');
        builder.append("questionType: ").append(resolveQuestionType(source.question)).append('\n');
        if (source.question != null && source.question.getYear() != null) {
            builder.append("year: ").append(source.question.getYear()).append('\n');
        }
        builder.append("questionTag: AI同类题\n");
        builder.append("difficulty: ").append(resolveDifficulty(source.question)).append('\n');
        builder.append("---\n\n");
        builder.append(body);
        return builder.toString().trim();
    }

    private String removeLeadingFrontMatter(String markdown) {
        if (markdown == null) {
            return "";
        }

        String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (!normalized.startsWith("---")) {
            return normalized;
        }

        String[] lines = normalized.split("\n", -1);
        if (lines.length < 2 || !"---".equals(lines[0].trim())) {
            return normalized;
        }

        for (int i = 1; i < lines.length; i++) {
            if ("---".equals(lines[i].trim())) {
                StringBuilder body = new StringBuilder();
                for (int j = i + 1; j < lines.length; j++) {
                    if (body.length() > 0) {
                        body.append('\n');
                    }
                    body.append(lines[j]);
                }
                return body.toString().trim();
            }
        }
        return normalized;
    }

    private String resolveCorrectAnswer(List<GkQuestionOption> options) {
        if (options == null || options.isEmpty()) {
            return "";
        }

        List<String> keys = new ArrayList<>();
        for (GkQuestionOption option : options) {
            if (option.getIsCorrect() != null && option.getIsCorrect() == 1) {
                keys.add(option.getOptionKey());
            }
        }
        return String.join("", keys);
    }

    private String normalizeAnswer(String answer) {
        if (answer == null) {
            return "";
        }
        return answer.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);
    }

    private boolean isCorrectAnswer(String userAnswer, String correctAnswer) {
        if (correctAnswer == null || correctAnswer.isBlank()) {
            return false;
        }
        return Objects.equals(normalizeAnswer(userAnswer), normalizeAnswer(correctAnswer));
    }

    private String buildFeedback(GkQuestion question,
                                 List<GkQuestionOption> options,
                                 String userAnswer,
                                 String correctAnswer,
                                 boolean correct) {
        StringBuilder builder = new StringBuilder();
        builder.append("正确答案：").append(formatAnswerWithText(correctAnswer, options)).append('\n');
        if (correct) {
            builder.append("判断：回答正确，已命中本题关键选项。\n");
        } else {
            builder.append("判断：回答错误，你选择的是 ")
                    .append(userAnswer.isBlank() ? "未作答" : formatAnswerWithText(userAnswer, options))
                    .append("。\n");
            builder.append("错因：")
                    .append(buildWrongReason(question, options, userAnswer, correctAnswer))
                    .append('\n');
        }
        if (question.getAnalysis() != null && !question.getAnalysis().isBlank()) {
            builder.append("解析：").append(question.getAnalysis()).append('\n');
        }
        if (question.getQuestionTag() != null && !question.getQuestionTag().isBlank()) {
            builder.append("建议复习点：").append(question.getQuestionTag()).append('\n');
        } else if (question.getQuestionType() != null && !question.getQuestionType().isBlank()) {
            builder.append("建议复习点：").append(question.getQuestionType()).append('\n');
        }
        return builder.toString().trim();
    }

    private String buildWrongReason(GkQuestion question,
                                    List<GkQuestionOption> options,
                                    String userAnswer,
                                    String correctAnswer) {
        String selectedText = findOptionText(options, userAnswer);
        String correctText = findOptionText(options, correctAnswer);

        StringBuilder reason = new StringBuilder();
        if (!selectedText.isBlank()) {
            reason.append("你选的“").append(selectedText).append("”不是本题最符合题干要求的选项");
        } else {
            reason.append("没有选中有效选项");
        }
        if (!correctText.isBlank()) {
            reason.append("，正确项“").append(correctText).append("”更贴合题干关键条件");
        }
        if (question.getQuestionTag() != null && !question.getQuestionTag().isBlank()) {
            reason.append("，说明还需要回到“").append(question.getQuestionTag()).append("”这个考点上复盘");
        } else if (question.getQuestionType() != null && !question.getQuestionType().isBlank()) {
            reason.append("，说明还需要复盘这类").append(question.getQuestionType()).append("的判断方法");
        }
        reason.append("。");
        return reason.toString();
    }

    private String formatAnswerWithText(String answer, List<GkQuestionOption> options) {
        String normalizedAnswer = normalizeAnswer(answer);
        if (normalizedAnswer.isBlank()) {
            return "未知";
        }

        List<String> parts = new ArrayList<>();
        for (int i = 0; i < normalizedAnswer.length(); i++) {
            String key = String.valueOf(normalizedAnswer.charAt(i));
            String optionText = findOptionText(options, key);
            if (optionText.isBlank()) {
                parts.add(key);
            } else {
                parts.add(key + "：" + optionText);
            }
        }
        return String.join("；", parts);
    }

    private String findOptionText(List<GkQuestionOption> options, String answer) {
        String normalizedAnswer = normalizeAnswer(answer);
        if (normalizedAnswer.isBlank() || options == null || options.isEmpty()) {
            return "";
        }

        for (GkQuestionOption option : options) {
            if (option == null || option.getOptionKey() == null) {
                continue;
            }
            String optionKey = normalizeAnswer(option.getOptionKey());
            if (normalizedAnswer.contains(optionKey)) {
                return option.getOptionText() == null ? "" : option.getOptionText().trim();
            }
        }
        return "";
    }

    private int normalizeCount(Integer count) {
        if (count == null || count <= 0) {
            return 3;
        }
        return Math.min(count, 5);
    }

    private String nvl(String text) {
        return text == null ? "" : text;
    }

    private static class PracticeSource {
        private final String sourceText;
        private final SimilarQuestionItem question;

        private PracticeSource(String sourceText, SimilarQuestionItem question) {
            this.sourceText = sourceText;
            this.question = question;
        }
    }
}
