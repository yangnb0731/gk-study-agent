package org.example.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.MutationResult;
import io.milvus.param.R;
import io.milvus.param.RpcStatus;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.DeleteParam;
import io.milvus.param.dml.InsertParam;
import org.example.config.FileUploadConfig;
import org.example.constant.MilvusConstants;
import org.example.dto.question.QuestionImportDefaults;
import org.example.dto.question.QuestionImportItemResult;
import org.example.dto.question.QuestionImportResult;
import org.example.entity.GkQuestion;
import org.example.entity.GkQuestionOption;
import org.example.mapper.GkQuestionMapper;
import org.example.mapper.GkQuestionOptionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.Set;

@Service
public class QuestionBankService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionBankService.class);
    private static final String SOURCE_TYPE_REAL_EXAM = "real_exam";

    @Autowired
    private QuestionMarkdownParser markdownParser;

    @Autowired
    private VectorEmbeddingService embeddingService;

    @Autowired
    private GkQuestionMapper questionMapper;

    @Autowired
    private GkQuestionOptionMapper questionOptionMapper;

    @Autowired
    private QuestionSimilarityService questionSimilarityService;

    @Autowired
    private QuestionSimilarityCacheService questionSimilarityCacheService;

    @Autowired
    private ObjectProvider<QuestionDraftImportService> questionDraftImportServiceProvider;

    @Autowired
    private ObjectProvider<MilvusServiceClient> milvusClientProvider;

    @Autowired
    private FileUploadConfig fileUploadConfig;

    @Transactional(rollbackFor = Exception.class)
    public QuestionImportResult importMarkdown(MultipartFile file, QuestionImportDefaults defaults) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }

        String originalFilename = sanitizeFilename(file.getOriginalFilename());
        Path savePath = saveUploadFile(file, originalFilename);
        String markdown = Files.readString(savePath, StandardCharsets.UTF_8);

        QuestionImportResult result = new QuestionImportResult();
        result.setFileName(originalFilename);
        result.setSavedPath(savePath.toString());

        importMarkdown(markdown, defaults, result);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public QuestionImportResult importMarkdown(String markdown, QuestionImportDefaults defaults, QuestionImportResult result) {
        List<QuestionMarkdownParser.ParsedQuestionDraft> drafts = markdownParser.parse(markdown, defaults);
        result.setParsedCount(drafts.size());

        int successCount = 0;
        int insertedCount = 0;
        int updatedCount = 0;
        int failedCount = 0;
        boolean shouldInvalidateSimilarityCache = false;

        for (QuestionMarkdownParser.ParsedQuestionDraft draft : drafts) {
            if (draft != null && (draft.getSourceType() == null || SOURCE_TYPE_REAL_EXAM.equalsIgnoreCase(draft.getSourceType()))) {
                shouldInvalidateSimilarityCache = true;
            }
            if (draft == null) {
                continue;
            }

            QuestionImportItemResult itemResult = new QuestionImportItemResult();
            itemResult.setTitle(draft.getQuestionTag() != null ? draft.getQuestionTag() : draft.getTitle());
            itemResult.setStemPreview(buildPreview(draft.getStem()));

            try {
                ImportOutcome outcome = questionDraftImportServiceProvider.getObject().importOne(draft);
                itemResult.setQuestionId(outcome.getQuestionId());
                itemResult.setMilvusPointId(outcome.getMilvusPointId());
                itemResult.setSuccess(true);
                itemResult.setUpdated(outcome.isUpdated());
                itemResult.setMessage(outcome.isUpdated() ? "更新成功" : "导入成功");

                successCount++;
                if (outcome.isUpdated()) {
                    updatedCount++;
                } else {
                    insertedCount++;
                }
            } catch (Exception e) {
                itemResult.setSuccess(false);
                itemResult.setMessage(e.getMessage());
                failedCount++;
                logger.error("导入题目失败: {}", itemResult.getStemPreview(), e);
            }

            result.getItems().add(itemResult);
        }

        result.setSuccessCount(successCount);
        result.setInsertedCount(insertedCount);
        result.setUpdatedCount(updatedCount);
        result.setFailedCount(failedCount);

        if (shouldInvalidateSimilarityCache && successCount > 0) {
            invalidateSimilarityCacheAfterCommit();
        }
        return result;
    }

    public List<org.example.dto.question.SimilarQuestionItem> listQuestions(String sourceType,
                                                                            String subject,
                                                                            String questionType,
                                                                            Integer year,
                                                                            String questionTag,
                                                                            Integer limit) {
        int actualLimit = normalizeLimit(limit);
        // 公共题目查询只展示真题，AI 生成题只保留在练习链路里。
        String actualSourceType = SOURCE_TYPE_REAL_EXAM;
        List<GkQuestion> questions = questionMapper.selectByFilters(
                actualSourceType,
                normalizeText(subject),
                normalizeText(questionType),
                year,
                normalizeText(questionTag),
                actualLimit
        );

        List<org.example.dto.question.SimilarQuestionItem> items = new ArrayList<>();
        for (GkQuestion question : questions) {
            items.add(questionSimilarityService.toQuestionItem(question));
        }
        return items;
    }

    public ImportOutcome saveQuestionDraftForImport(QuestionMarkdownParser.ParsedQuestionDraft draft) throws Exception {
        validateDraft(draft);

        String normalizedStem = normalizeText(draft.getStem());
        String stemHash = buildStemHash(draft, normalizedStem);
        GkQuestion existing = questionMapper.selectByStemHash(stemHash);

        boolean updated = existing != null;
        GkQuestion question = updated ? existing : new GkQuestion();
        question.setSourceType(draft.getSourceType());
        question.setSubject(draft.getSubject());
        question.setQuestionType(draft.getQuestionType());
        question.setYear(draft.getYear());
        question.setQuestionTag(resolveQuestionTag(draft));
        question.setDifficulty(resolveDifficulty(draft));
        question.setStem(normalizedStem);
        question.setStemHash(stemHash);
        question.setAnalysis(normalizeText(draft.getAnalysis()));

        if (updated) {
            questionMapper.update(question);
        } else {
            questionMapper.insert(question);
        }

        if (question.getId() == null) {
            throw new IllegalStateException("题目ID生成失败");
        }

        questionOptionMapper.deleteByQuestionId(question.getId());
        if (!draft.getOptions().isEmpty()) {
            questionOptionMapper.insertBatch(buildOptions(question.getId(), draft));
        }

        // AI 题只服务于练习，不进入检索库，避免占用向量资源或污染真题召回。
        if ("ai_generated".equalsIgnoreCase(question.getSourceType())) {
            if (existing != null && existing.getMilvusPointId() != null) {
                deleteMilvusById(existing.getMilvusPointId());
            }
            question.setMilvusPointId(null);
            questionMapper.update(question);
            ImportOutcome outcome = new ImportOutcome();
            outcome.setQuestionId(question.getId());
            outcome.setUpdated(updated);
            return outcome;
        }

        String milvusPointId = determineMilvusPointId(question.getId(), existing != null ? existing.getMilvusPointId() : null);
        String content = buildMilvusContent(question, draft);

        if (existing != null && existing.getMilvusPointId() != null && !Objects.equals(existing.getMilvusPointId(), milvusPointId)) {
            deleteMilvusById(existing.getMilvusPointId());
        }
        if (existing != null && existing.getMilvusPointId() != null && Objects.equals(existing.getMilvusPointId(), milvusPointId)) {
            deleteMilvusById(milvusPointId);
        }

        List<Float> vector = embeddingService.generateEmbedding(content);
        insertQuestionVector(question, milvusPointId, content, vector, draft);

        if (!Objects.equals(question.getMilvusPointId(), milvusPointId)) {
            question.setMilvusPointId(milvusPointId);
            questionMapper.update(question);
        }

        ImportOutcome outcome = new ImportOutcome();
        outcome.setQuestionId(question.getId());
        outcome.setMilvusPointId(milvusPointId);
        outcome.setUpdated(updated);
        return outcome;
    }

    public void deleteMilvusById(String pointId) {
        try {
            if (pointId == null || pointId.isBlank()) {
                return;
            }

            MilvusServiceClient milvusClient = milvusClientProvider.getObject();
            ensureCollectionLoaded(milvusClient);

            String escapedId = pointId.replace("\"", "\\\"");
            DeleteParam deleteParam = DeleteParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .withExpr(String.format("id == \"%s\"", escapedId))
                    .build();

            R<MutationResult> response = milvusClient.delete(deleteParam);
            if (response.getStatus() != 0) {
                logger.warn("删除旧题目向量失败: {}", response.getMessage());
            }
        } catch (Exception e) {
            logger.warn("删除旧题目向量失败: {}", e.getMessage());
        }
    }

    private void insertQuestionVector(GkQuestion question,
                                      String milvusPointId,
                                      String content,
                                      List<Float> vector,
                                      QuestionMarkdownParser.ParsedQuestionDraft draft) throws Exception {
        MilvusServiceClient milvusClient = milvusClientProvider.getObject();
        ensureCollectionLoaded(milvusClient);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("docType", "question");
        metadata.put("questionId", question.getId());
        metadata.put("milvusPointId", milvusPointId);
        metadata.put("sourceType", question.getSourceType());
        metadata.put("subject", question.getSubject());
        metadata.put("questionType", question.getQuestionType());
        metadata.put("year", question.getYear());
        metadata.put("questionTag", question.getQuestionTag());
        metadata.put("difficulty", question.getDifficulty());
        metadata.put("answerKeys", String.join(",", draft.getAnswerKeys()));

        Gson gson = new Gson();
        JsonObject metadataJson = gson.toJsonTree(metadata).getAsJsonObject();

        List<InsertParam.Field> fields = new ArrayList<>();
        fields.add(new InsertParam.Field("id", Collections.singletonList(milvusPointId)));
        fields.add(new InsertParam.Field("content", Collections.singletonList(content)));
        fields.add(new InsertParam.Field("vector", Collections.singletonList(vector)));
        fields.add(new InsertParam.Field("metadata", Collections.singletonList(metadataJson)));

        InsertParam insertParam = InsertParam.newBuilder()
                .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                .withFields(fields)
                .build();

        R<MutationResult> response = milvusClient.insert(insertParam);
        if (response.getStatus() != 0) {
            throw new RuntimeException("题目向量写入失败: " + response.getMessage());
        }
    }

    private void ensureCollectionLoaded(MilvusServiceClient milvusClient) {
        R<RpcStatus> loadResponse = milvusClient.loadCollection(
                LoadCollectionParam.newBuilder()
                        .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                        .build()
        );

        if (loadResponse.getStatus() != 0 && loadResponse.getStatus() != 65535) {
            throw new RuntimeException("加载 Milvus collection 失败: " + loadResponse.getMessage());
        }
    }

    private List<GkQuestionOption> buildOptions(Long questionId,
                                                QuestionMarkdownParser.ParsedQuestionDraft draft) {
        List<GkQuestionOption> options = new ArrayList<>();
        Set<String> answerKeys = new java.util.LinkedHashSet<>(draft.getAnswerKeys());

        for (QuestionMarkdownParser.ParsedOptionDraft optionDraft : draft.getOptions()) {
            GkQuestionOption option = new GkQuestionOption();
            option.setQuestionId(questionId);
            option.setOptionKey(optionDraft.getOptionKey());
            option.setOptionText(normalizeText(optionDraft.getOptionText()));
            option.setIsCorrect(answerKeys.contains(optionDraft.getOptionKey()) ? 1 : 0);
            option.setSortOrder(optionDraft.getSortOrder());
            options.add(option);
        }

        return options;
    }

    private String buildMilvusContent(GkQuestion question, QuestionMarkdownParser.ParsedQuestionDraft draft) {
        StringBuilder builder = new StringBuilder();
        appendField(builder, "题目来源", question.getSourceType());
        appendField(builder, "科目", question.getSubject());
        appendField(builder, "题型", question.getQuestionType());
        appendField(builder, "年份", question.getYear());
        appendField(builder, "标签", question.getQuestionTag());
        appendField(builder, "难度", question.getDifficulty());
        builder.append("题干：\n").append(question.getStem()).append('\n');

        if (draft.getOptions() != null) {
            for (QuestionMarkdownParser.ParsedOptionDraft optionDraft : draft.getOptions()) {
                builder.append(optionDraft.getOptionKey()).append("：")
                        .append(normalizeText(optionDraft.getOptionText()))
                        .append('\n');
            }
        }

        if (question.getAnalysis() != null && !question.getAnalysis().isBlank()) {
            builder.append("解析：\n").append(question.getAnalysis()).append('\n');
        }

        if (!draft.getAnswerKeys().isEmpty()) {
            builder.append("答案：").append(String.join("", draft.getAnswerKeys())).append('\n');
        }

        return builder.toString().trim();
    }

    private void appendField(StringBuilder builder, String name, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value).trim();
        if (text.isBlank()) {
            return;
        }
        builder.append(name).append("：").append(text).append('\n');
    }

    private String determineMilvusPointId(Long questionId, String existingMilvusPointId) {
        if (existingMilvusPointId != null && !existingMilvusPointId.isBlank()) {
            return existingMilvusPointId;
        }
        return UUID.nameUUIDFromBytes(("question_" + questionId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private void validateDraft(QuestionMarkdownParser.ParsedQuestionDraft draft) {
        if (draft == null) {
            throw new IllegalArgumentException("题目内容不能为空");
        }
        if (draft.getStem() == null || draft.getStem().isBlank()) {
            throw new IllegalArgumentException("题干不能为空");
        }
        if (draft.getOptions() == null || draft.getOptions().size() < 2) {
            throw new IllegalArgumentException("题目至少需要两个选项");
        }
    }

    private String resolveQuestionTag(QuestionMarkdownParser.ParsedQuestionDraft draft) {
        if (draft.getQuestionTag() != null && !draft.getQuestionTag().isBlank()) {
            return draft.getQuestionTag().trim();
        }
        if (draft.getTitle() != null && !draft.getTitle().isBlank()) {
            return draft.getTitle().trim();
        }
        return null;
    }

    private Integer resolveDifficulty(QuestionMarkdownParser.ParsedQuestionDraft draft) {
        if (draft.getDifficulty() == null) {
            return 3;
        }
        int difficulty = draft.getDifficulty();
        return Math.max(1, Math.min(5, difficulty));
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return 20;
        }
        return Math.min(limit, 100);
    }

    private String buildPreview(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace('\n', ' ').trim();
        if (normalized.length() <= 80) {
            return normalized;
        }
        return normalized.substring(0, 80) + "...";
    }

    private String normalizeText(String text) {
        if (text == null) {
            return null;
        }
        return text.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private String buildStemHash(QuestionMarkdownParser.ParsedQuestionDraft draft, String normalizedStem) {
        String naturalKey = String.join("|",
                safe(draft.getSourceType()),
                safe(draft.getSubject()),
                safe(draft.getQuestionType()),
                draft.getYear() == null ? "NULL" : String.valueOf(draft.getYear()),
                normalizedStem == null ? "" : normalizedStem
        );
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(naturalKey.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest) {
                result.append(String.format("%02x", value));
            }
            return result.toString();
        } catch (Exception e) {
            throw new IllegalStateException("生成题目指纹失败", e);
        }
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private void invalidateSimilarityCacheAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    questionSimilarityCacheService.invalidateAll();
                }
            });
            return;
        }
        questionSimilarityCacheService.invalidateAll();
    }

    private Path saveUploadFile(MultipartFile file, String originalFilename) throws IOException {
        String rootPath = fileUploadConfig.getPath();
        Path uploadDir = Paths.get(rootPath, "questions").normalize();
        if (!Files.exists(uploadDir)) {
            Files.createDirectories(uploadDir);
        }

        Path filePath = uploadDir.resolve(originalFilename).normalize();
        if (Files.exists(filePath)) {
            Files.delete(filePath);
        }
        Files.copy(file.getInputStream(), filePath);
        return filePath;
    }

    private String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "question-import.md";
        }
        return Paths.get(originalFilename).getFileName().toString();
    }

    public static class ImportOutcome {
        private Long questionId;
        private String milvusPointId;
        private boolean updated;

        public Long getQuestionId() {
            return questionId;
        }

        public void setQuestionId(Long questionId) {
            this.questionId = questionId;
        }

        public String getMilvusPointId() {
            return milvusPointId;
        }

        public void setMilvusPointId(String milvusPointId) {
            this.milvusPointId = milvusPointId;
        }

        public boolean isUpdated() {
            return updated;
        }

        public void setUpdated(boolean updated) {
            this.updated = updated;
        }
    }
}
