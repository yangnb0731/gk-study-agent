package org.example.controller;

import org.example.dto.evaluation.RagEvaluationReport;
import org.example.dto.evaluation.RagEvaluationRequest;
import org.example.service.RagEvaluationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rag/evaluation")
public class RagEvaluationController {

    private final RagEvaluationService ragEvaluationService;

    public RagEvaluationController(RagEvaluationService ragEvaluationService) {
        this.ragEvaluationService = ragEvaluationService;
    }

    @PostMapping("/run")
    public ResponseEntity<RagEvaluationReport> run(@RequestBody RagEvaluationRequest request) {
        return ResponseEntity.ok(ragEvaluationService.evaluate(request));
    }
}
