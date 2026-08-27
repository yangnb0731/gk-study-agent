package org.example.dto.cache;

import lombok.Getter;
import lombok.Setter;
import org.example.service.VectorSearchService;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class StudyDocumentSearchCacheState {

    private String query;

    private Integer topK;

    private Long cachedAt;

    private List<VectorSearchService.SearchResult> items = new ArrayList<>();
}
