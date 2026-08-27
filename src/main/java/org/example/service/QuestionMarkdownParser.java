package org.example.service;

import lombok.Getter;
import lombok.Setter;
import org.example.dto.question.QuestionImportDefaults;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QuestionMarkdownParser {

    private static final Logger logger = LoggerFactory.getLogger(QuestionMarkdownParser.class);

    private static final Pattern FRONT_MATTER_DELIMITER = Pattern.compile("^---\\s*$");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{2,6})\\s*(.+?)\\s*$");
    private static final Pattern OPTION_PATTERN = Pattern.compile("^\\s*([A-Da-dＡ-Ｄ])(?:[\\.、．:：\\)]|\\s+)\\s*(.+?)\\s*$");
    private static final Pattern ANSWER_PATTERN = Pattern.compile("^(?:答案|参考答案|正确答案)\\s*[:：]\\s*(.+)$");
    private static final Pattern ANALYSIS_PATTERN = Pattern.compile("^(?:解析|答案解析)\\s*[:：]?\\s*(.*)$");
    private static final Pattern STEM_PATTERN = Pattern.compile("^(?:题干|材料|问题)\\s*[:：]?\\s*(.*)$");
    private static final Pattern TITLE_NUMBER_PREFIX = Pattern.compile("^\\s*(?:第\\s*)?\\d+[\\s\\._、\\.\\-:：)]*");

    public List<ParsedQuestionDraft> parse(String markdown, QuestionImportDefaults defaults) {
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }

        QuestionImportDefaults effectiveDefaults = defaults == null ? new QuestionImportDefaults() : defaults;
        String normalized = normalizeLineEndings(markdown);

        FrontMatterResult frontMatterResult = extractFrontMatter(normalized);
        Map<String, String> frontMatter = frontMatterResult.frontMatter;
        String body = frontMatterResult.body;

        List<QuestionBlock> blocks = splitIntoBlocks(body);
        List<ParsedQuestionDraft> drafts = new ArrayList<>();

        for (QuestionBlock block : blocks) {
            ParsedQuestionDraft draft = parseBlock(block, frontMatter, effectiveDefaults);
            if (draft != null && draft.hasMeaningfulContent()) {
                drafts.add(draft);
            }
        }

        logger.info("Markdown 解析完成，原始块数: {}, 有效题目数: {}", blocks.size(), drafts.size());
        return drafts;
    }

    private ParsedQuestionDraft parseBlock(QuestionBlock block,
                                           Map<String, String> frontMatter,
                                           QuestionImportDefaults defaults) {
        ParsedQuestionDraft draft = new ParsedQuestionDraft();
        draft.setTitle(block.getTitle());
        draft.setSourceType(resolveString(frontMatter, "sourceType", defaults.getSourceType()));
        draft.setSubject(resolveString(frontMatter, "subject", defaults.getSubject()));
        draft.setQuestionType(resolveString(frontMatter, "questionType", defaults.getQuestionType()));
        draft.setYear(resolveInteger(frontMatter, "year", defaults.getYear()));
        draft.setQuestionTag(resolveString(frontMatter, "questionTag", defaults.getQuestionTag()));
        draft.setDifficulty(resolveInteger(frontMatter, "difficulty", defaults.getDifficulty()));
        if (draft.getDifficulty() == null) {
            draft.setDifficulty(3);
        }

        StringBuilder stem = new StringBuilder();
        StringBuilder analysis = new StringBuilder();
        List<ParsedOptionDraft> options = new ArrayList<>();
        ParsedOptionDraft currentOption = null;
        Section currentSection = Section.STEM;

        String[] lines = block.getContent().split("\n", -1);
        for (String rawLine : lines) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                appendBlankLine(currentSection, stem, analysis, currentOption);
                continue;
            }

            Matcher answerMatcher = ANSWER_PATTERN.matcher(line);
            if (answerMatcher.matches()) {
                draft.getAnswerKeys().addAll(parseAnswerKeys(answerMatcher.group(1)));
                currentSection = Section.ANSWER;
                currentOption = null;
                continue;
            }

            Matcher analysisMatcher = ANALYSIS_PATTERN.matcher(line);
            if (analysisMatcher.matches()) {
                currentSection = Section.ANALYSIS;
                currentOption = null;
                String rest = analysisMatcher.group(1);
                if (rest != null && !rest.isBlank()) {
                    appendText(analysis, rest);
                }
                continue;
            }

            Matcher stemMatcher = STEM_PATTERN.matcher(line);
            if (stemMatcher.matches()) {
                currentSection = Section.STEM;
                currentOption = null;
                String rest = stemMatcher.group(1);
                if (rest != null && !rest.isBlank()) {
                    appendText(stem, rest);
                }
                continue;
            }

            Matcher optionMatcher = OPTION_PATTERN.matcher(line);
            if (optionMatcher.matches()) {
                currentSection = Section.OPTIONS;
                String optionKey = normalizeOptionKey(optionMatcher.group(1));
                String optionText = optionMatcher.group(2) == null ? "" : optionMatcher.group(2).trim();
                currentOption = new ParsedOptionDraft();
                currentOption.setOptionKey(optionKey);
                currentOption.setOptionText(optionText);
                currentOption.setSortOrder(options.size());
                options.add(currentOption);
                continue;
            }

            if (currentSection == Section.OPTIONS && currentOption != null) {
                appendText(currentOption, line);
                continue;
            }

            if (currentSection == Section.ANALYSIS) {
                appendText(analysis, line);
            } else {
                appendText(stem, line);
            }
        }

        draft.setStem(trimMultiLine(stem.toString()));
        draft.setAnalysis(trimMultiLine(analysis.toString()));
        draft.setOptions(options);

        if ((draft.getQuestionTag() == null || draft.getQuestionTag().isBlank()) && block.getTitle() != null) {
            String inferredTag = normalizeHeadingTitle(block.getTitle());
            if (inferredTag != null && !inferredTag.isBlank()) {
                draft.setQuestionTag(inferredTag);
            }
        }

        return draft;
    }

    private List<String> parseAnswerKeys(String answerText) {
        Set<String> answers = new LinkedHashSet<>();
        if (answerText != null) {
            Matcher matcher = Pattern.compile("[A-Da-d]").matcher(answerText);
            while (matcher.find()) {
                answers.add(normalizeOptionKey(matcher.group()));
            }
        }
        return new ArrayList<>(answers);
    }

    private void appendText(StringBuilder builder, String text) {
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(text);
    }

    private void appendText(ParsedOptionDraft option, String text) {
        if (option.getOptionText() == null || option.getOptionText().isBlank()) {
            option.setOptionText(text);
        } else {
            option.setOptionText(option.getOptionText() + " " + text);
        }
    }

    private void appendBlankLine(Section section, StringBuilder stem, StringBuilder analysis, ParsedOptionDraft option) {
        if (section == Section.ANALYSIS) {
            if (analysis.length() > 0 && analysis.charAt(analysis.length() - 1) != '\n') {
                analysis.append('\n');
            }
        } else if (section == Section.OPTIONS && option != null) {
            if (option.getOptionText() != null && !option.getOptionText().endsWith(" ")) {
                option.setOptionText(option.getOptionText() + " ");
            }
        } else {
            if (stem.length() > 0 && stem.charAt(stem.length() - 1) != '\n') {
                stem.append('\n');
            }
        }
    }

    private String trimMultiLine(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.split("\n");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            String line = part == null ? "" : part.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
        }
        return builder.toString().trim();
    }

    private String normalizeLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private FrontMatterResult extractFrontMatter(String markdown) {
        String[] lines = markdown.split("\n", -1);
        int firstNonBlank = 0;
        while (firstNonBlank < lines.length && lines[firstNonBlank].trim().isEmpty()) {
            firstNonBlank++;
        }

        if (firstNonBlank >= lines.length || !FRONT_MATTER_DELIMITER.matcher(lines[firstNonBlank].trim()).matches()) {
            return new FrontMatterResult(Map.of(), markdown);
        }

        Map<String, String> frontMatter = new LinkedHashMap<>();
        int endIndex = -1;
        for (int i = firstNonBlank + 1; i < lines.length; i++) {
            if (FRONT_MATTER_DELIMITER.matcher(lines[i].trim()).matches()) {
                endIndex = i;
                break;
            }

            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            int separator = line.indexOf(':');
            if (separator < 0) {
                separator = line.indexOf('=');
            }
            if (separator > 0) {
                String key = line.substring(0, separator).trim();
                String value = line.substring(separator + 1).trim();
                if (!key.isEmpty() && !value.isEmpty()) {
                    frontMatter.put(key.toLowerCase(Locale.ROOT), value);
                }
            }
        }

        if (endIndex < 0) {
            return new FrontMatterResult(frontMatter, markdown);
        }

        StringBuilder body = new StringBuilder();
        for (int i = endIndex + 1; i < lines.length; i++) {
            if (body.length() > 0) {
                body.append('\n');
            }
            body.append(lines[i]);
        }
        return new FrontMatterResult(frontMatter, body.toString());
    }

    private List<QuestionBlock> splitIntoBlocks(String body) {
        List<QuestionBlock> blocks = new ArrayList<>();
        String[] lines = body.split("\n", -1);
        QuestionBlock current = null;

        for (String rawLine : lines) {
            String line = rawLine == null ? "" : rawLine;
            Matcher matcher = HEADING_PATTERN.matcher(line.trim());
            if (matcher.matches()) {
                if (current != null && current.hasMeaningfulContent()) {
                    blocks.add(current);
                }
                current = new QuestionBlock(normalizeHeadingTitle(matcher.group(2)));
                continue;
            }

            if (current == null) {
                current = new QuestionBlock(null);
            }
            current.append(line);
        }

        if (current != null && current.hasMeaningfulContent()) {
            blocks.add(current);
        }

        if (blocks.isEmpty() && body != null && !body.isBlank()) {
            blocks.add(new QuestionBlock(null, body));
        }

        return blocks;
    }

    private String normalizeHeadingTitle(String title) {
        if (title == null) {
            return null;
        }
        String normalized = TITLE_NUMBER_PREFIX.matcher(title.trim()).replaceFirst("");
        normalized = normalized.replaceAll("^[\\s:：\\.、\\-]+", "").trim();
        return normalized.isBlank() ? title.trim() : normalized;
    }

    private String normalizeOptionKey(String key) {
        if (key == null) {
            return null;
        }
        String normalized = key.trim().toUpperCase(Locale.ROOT);
        normalized = normalized.replace('Ａ', 'A').replace('Ｂ', 'B').replace('Ｃ', 'C').replace('Ｄ', 'D');
        return normalized;
    }

    private String resolveString(Map<String, String> frontMatter, String key, String fallback) {
        String value = frontMatter.get(key.toLowerCase(Locale.ROOT));
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    private Integer resolveInteger(Map<String, String> frontMatter, String key, Integer fallback) {
        String value = frontMatter.get(key.toLowerCase(Locale.ROOT));
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private enum Section {
        STEM,
        OPTIONS,
        ANSWER,
        ANALYSIS
    }

    @Getter
    @Setter
    public static class ParsedQuestionDraft {
        private String sourceType;
        private String subject;
        private String questionType;
        private Integer year;
        private String questionTag;
        private Integer difficulty;
        private String title;
        private String stem;
        private String analysis;
        private final List<String> answerKeys = new ArrayList<>();
        private List<ParsedOptionDraft> options = new ArrayList<>();

        public boolean hasMeaningfulContent() {
            return (stem != null && !stem.isBlank())
                    || (analysis != null && !analysis.isBlank())
                    || (options != null && !options.isEmpty());
        }
    }

    @Getter
    @Setter
    public static class ParsedOptionDraft {
        private String optionKey;
        private String optionText;
        private Integer sortOrder;
    }

    @Getter
    private static class FrontMatterResult {
        private final Map<String, String> frontMatter;
        private final String body;

        private FrontMatterResult(Map<String, String> frontMatter, String body) {
            this.frontMatter = frontMatter;
            this.body = body;
        }
    }

    private static class QuestionBlock {
        private String title;
        private final StringBuilder content = new StringBuilder();

        private QuestionBlock(String title) {
            this.title = title;
        }

        private QuestionBlock(String title, String content) {
            this.title = title;
            if (content != null) {
                this.content.append(content);
            }
        }

        public String getTitle() {
            return title;
        }

        private void append(String line) {
            if (content.length() > 0) {
                content.append('\n');
            }
            content.append(line);
        }

        public String getContent() {
            return content.toString();
        }

        public boolean hasMeaningfulContent() {
            return content.length() > 0 && !content.toString().trim().isBlank();
        }
    }
}
