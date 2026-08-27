package org.example.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.dto.ingest.IngestEventMessage;
import org.example.entity.GkIngestJob;
import org.example.entity.GkOutboxEvent;
import org.example.mapper.GkIngestJobMapper;
import org.example.mapper.GkOutboxEventMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class IngestJobService {

    private static final Logger logger = LoggerFactory.getLogger(IngestJobService.class);
    private static final String TOPIC_TAG = "DOCUMENT_INGEST";

    private final GkIngestJobMapper ingestJobMapper;
    private final GkOutboxEventMapper outboxEventMapper;
    private final UploadedFileIngestService uploadedFileIngestService;
    private final ObjectMapper objectMapper;

    @Value("${gk.ingest.topic:gk-ingest-topic}")
    private String topic;

    public IngestJobService(GkIngestJobMapper ingestJobMapper,
                            GkOutboxEventMapper outboxEventMapper,
                            UploadedFileIngestService uploadedFileIngestService,
                            ObjectMapper objectMapper) {
        this.ingestJobMapper = ingestJobMapper;
        this.outboxEventMapper = outboxEventMapper;
        this.uploadedFileIngestService = uploadedFileIngestService;
        this.objectMapper = objectMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public GkIngestJob createJob(String fileName, String filePath, String docType) {
        GkIngestJob job = new GkIngestJob();
        job.setJobKey(UUID.randomUUID().toString());
        job.setFileName(fileName);
        job.setFilePath(filePath);
        job.setDocType(docType);
        job.setStatus("PENDING");
        job.setProgress(0);
        job.setRetryCount(0);
        ingestJobMapper.insert(job);
        insertOutboxEvent(job);
        logger.info("资料入库任务已创建, jobId={}, file={}, docType={}", job.getId(), fileName, docType);
        return job;
    }

    public GkIngestJob getJob(Long jobId) {
        return jobId == null ? null : ingestJobMapper.selectById(jobId);
    }

    public boolean hasActiveJob(String filePath) {
        return filePath != null && ingestJobMapper.selectActiveByFilePath(filePath) != null;
    }

    public void processJob(Long jobId, boolean finalAttempt) {
        GkIngestJob job = ingestJobMapper.selectById(jobId);
        if (job == null) {
            throw new IllegalArgumentException("入库任务不存在: " + jobId);
        }
        if ("SUCCESS".equals(job.getStatus())) {
            logger.info("忽略已成功的重复入库消息, jobId={}", jobId);
            return;
        }
        if (ingestJobMapper.claim(jobId) == 0) {
            logger.info("入库任务未获得执行权，按幂等消息跳过, jobId={}, status={}", jobId, job.getStatus());
            return;
        }

        try {
            logger.info("开始执行异步资料入库, jobId={}, file={}, docType={}",
                    jobId, job.getFileName(), job.getDocType());
            UploadedFileIngestService.IngestResult result = uploadedFileIngestService.process(
                    Path.of(job.getFilePath()), job.getFileName(), job.getDocType());
            if (result.failedQuestionCount() != null && result.failedQuestionCount() > 0) {
                throw new IllegalStateException("题库导入部分失败: " + result.failedQuestionCount() + " 条");
            }
            ingestJobMapper.markSuccess(jobId);
            logger.info("异步资料入库完成, jobId={}", jobId);
        } catch (Exception e) {
            String status = finalAttempt ? "DEAD" : "RETRY";
            ingestJobMapper.markFailure(jobId, status, abbreviate(e.getMessage(), 1000));
            logger.error("异步资料入库失败, jobId={}, status={}", jobId, status, e);
            throw new RuntimeException(e);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public GkIngestJob retryFailedJob(Long jobId) {
        GkIngestJob job = ingestJobMapper.selectById(jobId);
        if (job == null) {
            throw new IllegalArgumentException("入库任务不存在");
        }
        if (ingestJobMapper.resetForRetry(jobId) == 0) {
            throw new IllegalStateException("只有 FAILED 或 DEAD 任务可以手动重试");
        }
        job.setStatus("PENDING");
        insertOutboxEvent(job);
        return ingestJobMapper.selectById(jobId);
    }

    public void markDispatchDead(Long jobId, String message) {
        if (jobId != null) {
            ingestJobMapper.markFailure(jobId, "FAILED", abbreviate(message, 1000));
        }
    }

    private void insertOutboxEvent(GkIngestJob job) {
        try {
            String eventId = UUID.randomUUID().toString();
            GkOutboxEvent event = new GkOutboxEvent();
            event.setEventId(eventId);
            event.setAggregateType("INGEST_JOB");
            event.setAggregateId(String.valueOf(job.getId()));
            event.setTopic(topic);
            event.setTag(TOPIC_TAG);
            event.setPayload(objectMapper.writeValueAsString(new IngestEventMessage(eventId, job.getId())));
            event.setStatus("PENDING");
            event.setRetryCount(0);
            event.setNextRetryAt(LocalDateTime.now());
            outboxEventMapper.insert(event);
        } catch (Exception e) {
            throw new IllegalStateException("创建 Outbox 事件失败", e);
        }
    }

    private String abbreviate(String value, int maxLength) {
        if (value == null) {
            return "未知错误";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
