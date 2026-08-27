package org.example.controller;

import org.example.dto.question.QuestionImportDefaults;
import org.example.dto.question.QuestionImportResult;
import org.example.dto.question.QuestionSimilarityRequest;
import org.example.dto.question.QuestionSimilarityResponse;
import org.example.dto.question.SimilarQuestionItem;
import org.example.service.QuestionBankService;
import org.example.service.QuestionSimilarityService;
import org.example.service.FileUploadService;
import org.example.dto.FileUploadRes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private static final Logger logger = LoggerFactory.getLogger(QuestionController.class);

    @Autowired
    private QuestionBankService questionBankService;

    @Autowired
    private QuestionSimilarityService questionSimilarityService;

    @Autowired
    private FileUploadService fileUploadService;

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<?>> importMarkdown(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sourceType", required = false) String sourceType,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "questionType", required = false) String questionType,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "questionTag", required = false) String questionTag,
            @RequestParam(value = "difficulty", required = false) Integer difficulty) {
        try {
            // 统一复用文件上传服务，保证题库专用上传也遵守异步入库开关和同名任务幂等规则。
            FileUploadRes result = fileUploadService.upload(file, "question");
            return ResponseEntity.ok(ApiResponse.success(result));
        } catch (Exception e) {
            logger.error("题库 Markdown 导入失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @PostMapping("/similar")
    public ResponseEntity<ApiResponse<QuestionSimilarityResponse>> searchSimilar(@RequestBody QuestionSimilarityRequest request) {
        try {
            QuestionSimilarityResponse response = questionSimilarityService.searchSimilarQuestions(request);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            logger.error("相似题查询失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<ApiResponse<java.util.List<SimilarQuestionItem>>> listQuestions(
            @RequestParam(value = "sourceType", required = false) String sourceType,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "questionType", required = false) String questionType,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "questionTag", required = false) String questionTag,
            @RequestParam(value = "limit", required = false) Integer limit) {
        try {
            java.util.List<SimilarQuestionItem> items = questionBankService.listQuestions(
                    sourceType, subject, questionType, year, questionTag, limit
            );
            return ResponseEntity.ok(ApiResponse.success(items));
        } catch (Exception e) {
            logger.error("查询题目列表失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SimilarQuestionItem>> getQuestionDetail(@PathVariable Long id) {
        try {
            SimilarQuestionItem item = questionSimilarityService.getQuestionDetail(id);
            if (item == null) {
                return ResponseEntity.ok(ApiResponse.error("题目不存在"));
            }
            return ResponseEntity.ok(ApiResponse.success(item));
        } catch (Exception e) {
            logger.error("查询题目详情失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @lombok.Getter
    @lombok.Setter
    public static class ApiResponse<T> {
        private int code;
        private String message;
        private T data;

        public static <T> ApiResponse<T> success(T data) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setCode(200);
            response.setMessage("success");
            response.setData(data);
            return response;
        }

        public static <T> ApiResponse<T> error(String message) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setCode(500);
            response.setMessage(message);
            return response;
        }
    }
}
