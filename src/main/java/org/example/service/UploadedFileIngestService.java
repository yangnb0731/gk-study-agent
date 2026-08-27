package org.example.service;

import org.example.dto.question.QuestionImportDefaults;
import org.example.dto.question.QuestionImportResult;
import org.example.service.QuestionMarkdownParser.ParsedQuestionDraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class UploadedFileIngestService {

    private static final Logger logger = LoggerFactory.getLogger(UploadedFileIngestService.class);

    private final VectorIndexService vectorIndexService;
    private final QuestionBankService questionBankService;
    private final QuestionMarkdownParser questionMarkdownParser;

    public UploadedFileIngestService(VectorIndexService vectorIndexService,
                                     QuestionBankService questionBankService,
                                     QuestionMarkdownParser questionMarkdownParser) {
        this.vectorIndexService = vectorIndexService;
        this.questionBankService = questionBankService;
        this.questionMarkdownParser = questionMarkdownParser;
    }

    public IngestResult process(Path filePath, String originalFilename, String docType) throws Exception {
        // 上传入口明确指定的类型优先，文件头和内容识别仅用于兼容旧入口。
        String effectiveDocType = resolveDocumentType(filePath, docType);
        if (!effectiveDocType.equalsIgnoreCase(docType)) {
            logger.warn(
                    "修正异步入库类型, file={}, jobDocType={}, detectedDocType={}",
                    filePath, docType, effectiveDocType);
        }

        if ("question".equalsIgnoreCase(effectiveDocType)) {
            String content = Files.readString(filePath, StandardCharsets.UTF_8);
            QuestionImportResult result = new QuestionImportResult();
            result.setFileName(originalFilename);
            result.setSavedPath(filePath.toString());
            questionBankService.importMarkdown(content, buildQuestionDefaults(), result);
            return new IngestResult(result.getParsedCount(), result.getSuccessCount(), result.getFailedCount());
        }

        vectorIndexService.indexSingleFile(filePath.toString(), effectiveDocType);
        return new IngestResult(null, null, null);
    }

    public String resolveDocumentType(Path filePath) throws Exception {
        return resolveDocumentType(filePath, null);
    }

    public String resolveDocumentType(Path filePath, String requestedDocType) throws Exception {
        String fileName = filePath.getFileName() == null ? "" : filePath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!(fileName.endsWith(".md") || fileName.endsWith(".markdown") || fileName.endsWith(".txt"))) {
            return "document";
        }

        String normalizedRequestedType = normalizeDocumentType(requestedDocType);
        if (normalizedRequestedType != null) {
            return normalizedRequestedType;
        }

        String content = Files.readString(filePath, StandardCharsets.UTF_8);
        String explicitType = readFrontMatterValue(content, "docType");
        String normalizedExplicitType = normalizeDocumentType(explicitType);
        if (normalizedExplicitType != null) {
            return normalizedExplicitType;
        }

        List<ParsedQuestionDraft> drafts = questionMarkdownParser.parse(content, buildQuestionDefaults());
        for (ParsedQuestionDraft draft : drafts) {
            if (draft != null
                    && draft.getOptions() != null
                    && draft.getOptions().size() >= 2
                    && draft.getAnswerKeys() != null
                    && !draft.getAnswerKeys().isEmpty()) {
                return "question";
            }
        }
        return "document";
    }

    private String normalizeDocumentType(String docType) {
        if (docType == null || docType.isBlank()) {
            return null;
        }
        if ("question".equalsIgnoreCase(docType)) {
            return "question";
        }
        if ("document".equalsIgnoreCase(docType)
                || "material".equalsIgnoreCase(docType)
                || "concept".equalsIgnoreCase(docType)) {
            return "document";
        }
        return null;
    }

    private String readFrontMatterValue(String content, String key) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        int firstNonBlank = 0;
        while (firstNonBlank < lines.length && lines[firstNonBlank].trim().isEmpty()) {
            firstNonBlank++;
        }
        if (firstNonBlank >= lines.length || !"---".equals(lines[firstNonBlank].trim())) {
            return null;
        }
        Pattern pattern = Pattern.compile("^" + Pattern.quote(key) + "\\s*[:=]\\s*(.+)$", Pattern.CASE_INSENSITIVE);
        for (int i = firstNonBlank + 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if ("---".equals(line)) {
                break;
            }
            Matcher matcher = pattern.matcher(line);
            if (matcher.matches()) {
                return matcher.group(1).trim().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    private QuestionImportDefaults buildQuestionDefaults() {
        QuestionImportDefaults defaults = new QuestionImportDefaults();
        defaults.setSourceType("real_exam");
        defaults.setSubject("行测");
        defaults.setQuestionType("选择题");
        defaults.setDifficulty(3);
        return defaults;
    }

    public record IngestResult(Integer parsedQuestionCount,
                               Integer importedQuestionCount,
                               Integer failedQuestionCount) {
    }
}
