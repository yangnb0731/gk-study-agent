package org.example.controller;

import org.example.dto.dashboard.DashboardResponse;
import org.example.service.LearningDashboardService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class LearningDashboardController {

    private static final Logger logger = LoggerFactory.getLogger(LearningDashboardController.class);

    @Autowired
    private LearningDashboardService learningDashboardService;

    @GetMapping
    public ResponseEntity<ApiResponse<DashboardResponse>> getDashboard(@RequestParam(value = "userId", required = false) Long userId) {
        try {
            return ResponseEntity.ok(ApiResponse.success(learningDashboardService.getDashboard(userId)));
        } catch (Exception e) {
            logger.error("获取学习看板失败", e);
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
