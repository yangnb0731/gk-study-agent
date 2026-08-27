package org.example.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class Bm25ScoringService {

    private static final double K1 = 1.5D;
    private static final double B = 0.75D;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{IsHan}]+|[A-Za-z0-9]+");

    public List<ScoredText> score(String query, List<TextCandidate> candidates, int limit) {
        if (query == null || query.isBlank() || candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        Set<String> queryTerms = new LinkedHashSet<>(tokenize(query));
        if (queryTerms.isEmpty()) {
            return List.of();
        }

        List<List<String>> corpusTerms = new ArrayList<>();
        Map<String, Integer> documentFrequency = new HashMap<>();
        double totalLength = 0D;
        for (TextCandidate candidate : candidates) {
            List<String> terms = tokenize(candidate.text());
            corpusTerms.add(terms);
            totalLength += terms.size();
            Set<String> unique = new LinkedHashSet<>(terms);
            for (String term : queryTerms) {
                if (unique.contains(term)) {
                    documentFrequency.merge(term, 1, Integer::sum);
                }
            }
        }

        double averageLength = Math.max(1D, totalLength / candidates.size());
        List<ScoredText> scored = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            List<String> terms = corpusTerms.get(i);
            Map<String, Integer> frequencies = new HashMap<>();
            for (String term : terms) {
                frequencies.merge(term, 1, Integer::sum);
            }

            double score = 0D;
            for (String term : queryTerms) {
                int frequency = frequencies.getOrDefault(term, 0);
                if (frequency == 0) {
                    continue;
                }
                int df = documentFrequency.getOrDefault(term, 0);
                double idf = Math.log(1D + (candidates.size() - df + 0.5D) / (df + 0.5D));
                double denominator = frequency + K1 * (1D - B + B * terms.size() / averageLength);
                score += idf * frequency * (K1 + 1D) / denominator;
            }
            if (score > 0D) {
                scored.add(new ScoredText(candidates.get(i), score));
            }
        }

        scored.sort((left, right) -> Double.compare(right.score(), left.score()));
        return scored.subList(0, Math.min(Math.max(limit, 0), scored.size()));
    }

    public int countQueryTermHits(String query, String text) {
        if (query == null || text == null) {
            return 0;
        }
        Set<String> contentTerms = new LinkedHashSet<>(tokenize(text));
        int hits = 0;
        for (String term : new LinkedHashSet<>(tokenize(query))) {
            if (contentTerms.contains(term)) {
                hits++;
            }
        }
        return hits;
    }

    private List<String> tokenize(String text) {
        List<String> terms = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return terms;
        }
        Matcher matcher = TOKEN_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (token.codePoints().allMatch(this::isHan)) {
                int[] points = token.codePoints().toArray();
                if (points.length == 1) {
                    terms.add(token);
                } else {
                    for (int i = 0; i < points.length - 1; i++) {
                        terms.add(new String(points, i, 2));
                    }
                }
            } else if (token.length() >= 2) {
                terms.add(token);
            }
        }
        return terms;
    }

    private boolean isHan(int codePoint) {
        return Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN;
    }

    public record TextCandidate(String id, String text, String metadata) {
    }

    public record ScoredText(TextCandidate candidate, double score) {
    }
}
