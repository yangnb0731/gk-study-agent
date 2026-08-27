package org.example.controller;

import org.example.dto.question.QuestionExplainRequest;
import org.example.dto.question.QuestionExplainResponse;
import org.example.service.QuestionExplainService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/questions")
public class QuestionExplainController {

    private static final Logger logger = LoggerFactory.getLogger(QuestionExplainController.class);

    @Autowired
    private QuestionExplainService questionExplainService;

    @PostMapping("/explain")
    public ResponseEntity<ApiResponse<QuestionExplainResponse>> explain(@RequestBody QuestionExplainRequest request) {
        try {
            QuestionExplainResponse response = questionExplainService.explain(request);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            logger.error("错题讲解失败", e);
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
