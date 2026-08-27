package org.example.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class QuestionExplainOutputFormatter {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s*(.+?)\\s*$");
    private static final List<String> SECTION_ORDER = List.of("考点", "正确答案", "错因", "解题步骤", "同类题总结");
    private static final List<String> BLOCKED_KEYWORDS = List.of(
            "相似真题", "参考真题", "真题列表", "命中的真题", "真题清单", "真题展示",
            "AI原创练习题", "原创练习题", "补充真题", "参考练习题", "练习题列表"
    );

    private QuestionExplainOutputFormatter() {
    }

    static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }

        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        String jsonBlock = extractJsonBlock(normalized);
        if (jsonBlock != null) {
            String markdown = formatJson(jsonBlock);
            if (!markdown.isBlank()) {
                return markdown;
            }
        }

        String markdown = sanitizeMarkdown(normalized);
        return markdown.isBlank() ? stripBlockedLines(normalized) : markdown;
    }

    private static String formatJson(String jsonText) {
        try {
            JsonObject jsonObject = JsonParser.parseString(jsonText).getAsJsonObject();
            StringBuilder builder = new StringBuilder();
            for (String section : SECTION_ORDER) {
                String content = readText(jsonObject, section);
                if (content != null && !content.isBlank()) {
                    String cleaned = stripBlockedPhrases(stripBlockedLines(content.trim()));
                    if (!cleaned.isBlank()) {
                        appendSection(builder, section, cleaned);
                    }
                }
            }
            return builder.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String sanitizeMarkdown(String markdown) {
        String[] lines = markdown.split("\n", -1);
        Map<String, StringBuilder> sections = new LinkedHashMap<>();
        String currentSection = null;

        for (String line : lines) {
            String trimmed = line.trim();
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            if (headingMatcher.matches()) {
                String title = headingMatcher.group(2).trim();
                if (isAllowedSection(title)) {
                    currentSection = title;
                    sections.putIfAbsent(title, new StringBuilder());
                } else {
                    currentSection = null;
                }
                continue;
            }

            if (currentSection == null || containsBlockedKeyword(trimmed)) {
                continue;
            }

            StringBuilder sectionBuilder = sections.get(currentSection);
            if (sectionBuilder == null) {
                continue;
            }
            if (sectionBuilder.length() > 0) {
                sectionBuilder.append('\n');
            }
            sectionBuilder.append(line);
        }

        if (sections.isEmpty()) {
            return stripBlockedLines(markdown);
        }

        StringBuilder builder = new StringBuilder();
        for (String section : SECTION_ORDER) {
            StringBuilder sectionBuilder = sections.get(section);
            if (sectionBuilder == null) {
                continue;
            }
            String content = stripBlockedPhrases(sectionBuilder.toString().trim());
            if (content.isBlank()) {
                continue;
            }
            appendSection(builder, section, content);
        }
        return builder.toString().trim();
    }

    private static String extractJsonBlock(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return text.substring(start, end + 1);
    }

    private static String readText(JsonObject jsonObject, String key) {
        if (!jsonObject.has(key) || jsonObject.get(key).isJsonNull()) {
            return null;
        }
        return jsonObject.get(key).getAsString();
    }

    private static void appendSection(StringBuilder builder, String title, String content) {
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append("## ").append(title).append('\n');
        builder.append(content).append('\n');
    }

    private static boolean isAllowedSection(String title) {
        return SECTION_ORDER.contains(title);
    }

    private static boolean containsBlockedKeyword(String text) {
        for (String keyword : BLOCKED_KEYWORDS) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static String stripBlockedLines(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            if (containsBlockedKeyword(line)) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
        }
        return builder.toString().trim();
    }

    private static String stripBlockedPhrases(String text) {
        String result = text;
        for (String keyword : BLOCKED_KEYWORDS) {
            result = result.replace(keyword, "");
        }
        return result.replaceAll("\\n{3,}", "\n\n").trim();
    }
}
