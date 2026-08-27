package org.example.controller;

import org.example.dto.FileUploadRes;
import org.example.dto.UploadRecord;
import org.example.service.FileUploadService;
import org.example.service.IngestJobService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
public class FileUploadController {

    private static final Logger logger = LoggerFactory.getLogger(FileUploadController.class);

    @Autowired
    private FileUploadService fileUploadService;

    @Autowired
    private IngestJobService ingestJobService;

    @GetMapping("/api/upload/records")
    public ResponseEntity<?> listUploadRecords() {
        try {
            List<UploadRecord> records = fileUploadService.listUploadRecords();
            return ResponseEntity.ok(ApiResponse.success(records));
        } catch (Exception e) {
            logger.error("获取上传记录失败", e);
            ApiResponse<String> errorResponse = new ApiResponse<>();
            errorResponse.setCode(500);
            errorResponse.setMessage("获取上传记录失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    @PostMapping(value = "/api/upload", consumes = "multipart/form-data")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file,
                                    @RequestParam(value = "docType", defaultValue = "document") String docType) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body("文件不能为空");
        }

        try {
            FileUploadRes response = fileUploadService.upload(file, docType);

            // 使用统一的API响应格式
            ApiResponse<FileUploadRes> apiResponse = new ApiResponse<>();
            apiResponse.setCode(200);
            apiResponse.setMessage("success");
            apiResponse.setData(response);
            
            return ResponseEntity.ok(apiResponse);

        } catch (IOException e) {
            ApiResponse<String> errorResponse = new ApiResponse<>();
            errorResponse.setCode(500);
            errorResponse.setMessage("文件上传失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        } catch (Exception e) {
            logger.error("文件入库失败", e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @GetMapping("/api/upload/jobs/{jobId}")
    public ResponseEntity<?> getIngestJob(@org.springframework.web.bind.annotation.PathVariable Long jobId) {
        org.example.entity.GkIngestJob job = ingestJobService.getJob(jobId);
        return job == null
                ? ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("入库任务不存在"))
                : ResponseEntity.ok(ApiResponse.success(job));
    }

    @PostMapping("/api/upload/jobs/{jobId}/retry")
    public ResponseEntity<?> retryIngestJob(@org.springframework.web.bind.annotation.PathVariable Long jobId) {
        try {
            return ResponseEntity.ok(ApiResponse.success(ingestJobService.retryFailedJob(jobId)));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    /**
     * 统一 API 响应格式
     */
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

        public int getCode() {
            return code;
        }

        public void setCode(int code) {
            this.code = code;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public T getData() {
            return data;
        }

        public void setData(T data) {
            this.data = data;
        }
    }

}
