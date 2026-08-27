package org.example.service;

import com.google.gson.JsonObject;
import org.example.entity.GkDocumentChunk;
import org.example.entity.GkQuestion;
import org.example.mapper.GkDocumentChunkMapper;
import org.example.mapper.GkQuestionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class LexicalSearchService {

    private final GkDocumentChunkMapper documentChunkMapper;
    private final GkQuestionMapper questionMapper;
    private final Bm25ScoringService bm25ScoringService;

    @Value("${rag.hybrid.lexical-corpus-limit:2000}")
    private int corpusLimit;

    public LexicalSearchService(GkDocumentChunkMapper documentChunkMapper,
                                GkQuestionMapper questionMapper,
                                Bm25ScoringService bm25ScoringService) {
        this.documentChunkMapper = documentChunkMapper;
        this.questionMapper = questionMapper;
        this.bm25ScoringService = bm25ScoringService;
    }

    public List<VectorSearchService.SearchResult> searchStudyDocuments(String query, int limit) {
        List<GkDocumentChunk> chunks = documentChunkMapper.selectStudySearchCandidates(normalizeCorpusLimit());
        List<Bm25ScoringService.TextCandidate> candidates = new ArrayList<>();
        for (GkDocumentChunk chunk : chunks) {
            JsonObject metadata = new JsonObject();
            metadata.addProperty("docType", chunk.getDocType());
            metadata.addProperty("documentId", chunk.getDocumentId());
            metadata.addProperty("chunkIndex", chunk.getChunkNo());
            metadata.addProperty("title", chunk.getDocumentTitle());
            metadata.addProperty("_source", chunk.getSourcePath());
            candidates.add(new Bm25ScoringService.TextCandidate(
                    chunk.getMilvusPointId(), chunk.getChunkContent(), metadata.toString()));
        }
        return toResults(query, candidates, limit);
    }

    public List<VectorSearchService.SearchResult> searchRealQuestions(String query, int limit) {
        List<GkQuestion> questions = questionMapper.selectRecentQuestions("real_exam", null, null, normalizeCorpusLimit());
        List<Bm25ScoringService.TextCandidate> candidates = new ArrayList<>();
        for (GkQuestion question : questions) {
            JsonObject metadata = new JsonObject();
            metadata.addProperty("docType", "question");
            metadata.addProperty("sourceType", "real_exam");
            metadata.addProperty("questionId", question.getId());
            String id = question.getMilvusPointId() == null
                    ? "question:" + question.getId()
                    : question.getMilvusPointId();
            candidates.add(new Bm25ScoringService.TextCandidate(id, question.getStem(), metadata.toString()));
        }
        return toResults(query, candidates, limit);
    }

    private List<VectorSearchService.SearchResult> toResults(String query,
                                                              List<Bm25ScoringService.TextCandidate> candidates,
                                                              int limit) {
        List<Bm25ScoringService.ScoredText> scored = bm25ScoringService.score(query, candidates, limit);
        List<VectorSearchService.SearchResult> results = new ArrayList<>();
        for (int i = 0; i < scored.size(); i++) {
            Bm25ScoringService.ScoredText item = scored.get(i);
            VectorSearchService.SearchResult result = new VectorSearchService.SearchResult();
            result.setId(item.candidate().id());
            result.setContent(item.candidate().text());
            result.setMetadata(item.candidate().metadata());
            result.setLexicalRank(i + 1);
            result.setLexicalScore(item.score());
            result.setKeywordHitCount(bm25ScoringService.countQueryTermHits(query, item.candidate().text()));
            results.add(result);
        }
        return results;
    }

    private int normalizeCorpusLimit() {
        return Math.max(100, Math.min(corpusLimit, 10000));
    }
}
