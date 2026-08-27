package org.example.controller;

import lombok.Getter;
import lombok.Setter;
import org.example.service.VectorSearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rag")
public class RagDebugController {

    @Autowired
    private VectorSearchService vectorSearchService;

    @Value("${rag.top-k:3}")
    private int defaultTopK;

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> search(@RequestParam("query") String query,
                                                      @RequestParam(value = "topK", required = false) Integer topK) {
        return ResponseEntity.ok(doSearch(query, topK));
    }

    @PostMapping("/search")
    public ResponseEntity<Map<String, Object>> search(@RequestBody SearchRequest request) {
        return ResponseEntity.ok(doSearch(request.getQuery(), request.getTopK()));
    }

    private Map<String, Object> doSearch(String query, Integer topK) {
        int limit = topK == null || topK <= 0 ? defaultTopK : topK;
        List<VectorSearchService.SearchResult> results = vectorSearchService.searchStudyDocuments(query, limit);

        Map<String, Object> response = new HashMap<>();
        response.put("query", query);
        response.put("topK", limit);
        response.put("count", results.size());
        response.put("results", results);
        return response;
    }

    @Getter
    @Setter
    public static class SearchRequest {
        private String query;
        private Integer topK;
    }
}
