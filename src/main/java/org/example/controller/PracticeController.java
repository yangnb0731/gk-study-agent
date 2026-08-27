package org.example.controller;

import org.example.dto.practice.PracticeGenerateRequest;
import org.example.dto.practice.PracticeGenerateResponse;
import org.example.dto.practice.PracticeSessionRestoreResponse;
import org.example.dto.practice.PracticeSubmitRequest;
import org.example.dto.practice.PracticeSubmitResponse;
import org.example.service.QuestionPracticeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/practice")
public class PracticeController {

    private static final Logger logger = LoggerFactory.getLogger(PracticeController.class);

    @Autowired
    private QuestionPracticeService questionPracticeService;

    @PostMapping("/generate")
    public ResponseEntity<ApiResponse<PracticeGenerateResponse>> generate(@RequestBody PracticeGenerateRequest request) {
        try {
            PracticeGenerateResponse response = questionPracticeService.generatePracticeQuestions(request);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            logger.error("AI 出题失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<PracticeSubmitResponse>> submit(@RequestBody PracticeSubmitRequest request) {
        try {
            PracticeSubmitResponse response = questionPracticeService.submitAnswers(request);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            logger.error("练习提交失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<PracticeSessionRestoreResponse>> restore(@PathVariable Long sessionId) {
        try {
            PracticeSessionRestoreResponse response = questionPracticeService.restoreSession(sessionId);
            if (response == null) {
                return ResponseEntity.ok(ApiResponse.error("练习会话缓存不存在或已过期"));
            }
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            logger.error("恢复练习会话失败", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    @PostMapping("/session/{sessionId}/draft")
    public ResponseEntity<ApiResponse<Void>> saveDraft(@PathVariable Long sessionId,
                                                       @RequestBody(required = false) PracticeSubmitRequest request) {
        try {
            questionPracticeService.saveDraftAnswers(sessionId, request);
            return ResponseEntity.ok(ApiResponse.success(null));
        } catch (Exception e) {
            logger.error("保存练习草稿失败", e);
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
