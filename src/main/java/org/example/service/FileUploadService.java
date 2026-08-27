package org.example.service;

import org.example.config.FileUploadConfig;
import org.example.dto.FileUploadRes;
import org.example.dto.UploadRecord;
import org.example.entity.GkIngestJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Service
public class FileUploadService {

    private static final Logger logger = LoggerFactory.getLogger(FileUploadService.class);

    @Autowired
    private FileUploadConfig fileUploadConfig;

    @Autowired
    private UploadedFileIngestService uploadedFileIngestService;

    @Autowired
    private IngestJobService ingestJobService;

    @Value("${gk.ingest.async-enabled:false}")
    private boolean asyncIngestEnabled;

    public List<UploadRecord> listUploadRecords() throws IOException {
        Path uploadDir = getUploadDirectory();
        if (!Files.exists(uploadDir)) {
            return Collections.emptyList();
        }

        List<UploadRecord> records = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(uploadDir, 2, FileVisitOption.FOLLOW_LINKS)) {
            stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong(this::safeLastModified).reversed())
                    .forEach(path -> records.add(buildRecord(uploadDir, path)));
        }
        return records;
    }

    public FileUploadRes upload(MultipartFile file) throws IOException {
        return upload(file, null);
    }

    public FileUploadRes upload(MultipartFile file, String requestedDocType) throws IOException {
        validateFile(file);

        String originalFilename = sanitizeFilename(file.getOriginalFilename());
        Path uploadDir = getUploadDirectory();
        Files.createDirectories(uploadDir);

        Path filePath = uploadDir.resolve(originalFilename).normalize();
        ensureInsideUploadDirectory(uploadDir, filePath);

        if (asyncIngestEnabled && ingestJobService.hasActiveJob(filePath.toString())) {
            throw new FileUploadException("同名文件正在入库，请等待当前任务完成后再上传");
        }

        if (Files.exists(filePath)) {
            logger.info("文件已存在，将覆盖: {}", filePath);
            Files.delete(filePath);
        }

        Files.copy(file.getInputStream(), filePath);
        logger.info("文件上传成功: {}", filePath);

        String docType = detectDocumentType(filePath, requestedDocType);

        FileUploadRes response = new FileUploadRes(originalFilename, filePath.toString(), file.getSize());
        response.setDocumentType(docType);

        if (asyncIngestEnabled) {
            GkIngestJob job = ingestJobService.createJob(originalFilename, filePath.toString(), docType);
            response.setIngestJobId(job.getId());
            response.setIngestStatus(job.getStatus());
            logger.info("文件已进入 RocketMQ 异步入库队列, jobId={}, file={}", job.getId(), filePath);
            return response;
        }

        try {
            UploadedFileIngestService.IngestResult result =
                    uploadedFileIngestService.process(filePath, originalFilename, docType);
            response.setParsedQuestionCount(result.parsedQuestionCount());
            response.setImportedQuestionCount(result.importedQuestionCount());
            response.setIngestStatus("SUCCESS");
            logger.info("同步文件入库成功: {}", filePath);
        } catch (Exception e) {
            logger.error("同步文件入库失败: {}", filePath, e);
            throw new FileUploadException("文件已保存，但入库失败: " + e.getMessage(), e);
        }

        return response;
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new FileUploadException("文件不能为空");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new FileUploadException("文件名不能为空");
        }

        String extension = getFileExtension(originalFilename);
        if (!isAllowedExtension(extension)) {
            throw new FileUploadException("不支持的文件格式，仅支持: " + fileUploadConfig.getAllowedExtensions());
        }
    }

    private Path getUploadDirectory() {
        return Paths.get(fileUploadConfig.getPath()).normalize();
    }

    private void ensureInsideUploadDirectory(Path uploadDir, Path filePath) {
        if (!filePath.startsWith(uploadDir)) {
            throw new FileUploadException("非法文件路径");
        }
    }

    private String getFileExtension(String filename) {
        int lastIndex = filename.lastIndexOf('.');
        return lastIndex < 0 ? "" : filename.substring(lastIndex + 1).toLowerCase();
    }

    private boolean isAllowedExtension(String extension) {
        String allowedExtensions = fileUploadConfig.getAllowedExtensions();
        if (allowedExtensions == null || allowedExtensions.isBlank()) {
            return false;
        }
        return Arrays.stream(allowedExtensions.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .anyMatch(extension::equals);
    }

    private String sanitizeFilename(String originalFilename) {
        return Paths.get(originalFilename).getFileName().toString();
    }

    private String detectDocumentType(Path filePath, String requestedDocType) {
        try {
            return uploadedFileIngestService.resolveDocumentType(filePath, requestedDocType);
        } catch (Exception e) {
            logger.warn("识别题库 Markdown 失败，按普通资料处理: {}", e.getMessage());
        }
        return "document";
    }

    private UploadRecord buildRecord(Path uploadDir, Path filePath) {
        Path normalizedPath = filePath.normalize();
        UploadRecord record = new UploadRecord();
        String fileName = normalizedPath.getFileName() == null ? "" : normalizedPath.getFileName().toString();
        String relativePath = uploadDir.relativize(normalizedPath).toString().replace('\\', '/');

        record.setFileName(fileName);
        record.setRelativePath(relativePath);
        record.setAbsolutePath(normalizedPath.toString());
        record.setFileType(relativePath.startsWith("questions/") ? "question" : "document");
        record.setFileSize(safeSize(normalizedPath));
        record.setLastModifiedAt(safeLastModified(normalizedPath));
        return record;
    }

    private long safeSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0L;
        }
    }

    private long safeLastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    public static class FileUploadException extends RuntimeException {
        public FileUploadException(String message) {
            super(message);
        }

        public FileUploadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
