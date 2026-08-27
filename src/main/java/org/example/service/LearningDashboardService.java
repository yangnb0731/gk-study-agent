package org.example.service;

import org.example.dto.dashboard.AccuracyTrendItem;
import org.example.dto.dashboard.DashboardResponse;
import org.example.dto.dashboard.PracticeSessionSummary;
import org.example.dto.profile.ProfileRankItem;
import org.example.dto.profile.UserProfileResponse;
import org.example.mapper.GkPracticeAnswerMapper;
import org.example.mapper.GkPracticeSessionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class LearningDashboardService {

    private static final Long DEFAULT_USER_ID = 1L;
    private static final int SESSION_LIMIT = 5;
    private static final int TOP_RANK_LIMIT = 5;

    @Autowired
    private UserProfileService userProfileService;

    @Autowired
    private GkPracticeAnswerMapper practiceAnswerMapper;

    @Autowired
    private GkPracticeSessionMapper practiceSessionMapper;

    public DashboardResponse getDashboard(Long userId) {
        Long actualUserId = normalizeUserId(userId);
        UserProfileResponse profile = userProfileService.refreshProfile(actualUserId);

        DashboardResponse response = new DashboardResponse();
        response.setProfile(profile);

        List<AccuracyTrendItem> trendItems = practiceAnswerMapper.selectAccuracyTrend(actualUserId, SESSION_LIMIT, SESSION_LIMIT);
        response.setAccuracyTrend(trendItems == null ? new ArrayList<>() : trendItems);

        List<ProfileRankItem> subjectRank = practiceAnswerMapper.selectWrongSubjectRank(actualUserId, TOP_RANK_LIMIT, SESSION_LIMIT);
        List<ProfileRankItem> questionTypeRank = practiceAnswerMapper.selectWrongQuestionTypeRank(actualUserId, TOP_RANK_LIMIT, SESSION_LIMIT);
        List<PracticeSessionSummary> recentSessions = practiceSessionMapper.selectRecentSummariesByUserId(actualUserId, SESSION_LIMIT);

        response.setWrongSubjectRank(subjectRank == null ? new ArrayList<>() : subjectRank);
        response.setWrongQuestionTypeRank(questionTypeRank == null ? new ArrayList<>() : questionTypeRank);
        response.setRecentSessions(recentSessions == null ? new ArrayList<>() : recentSessions);

        int totalAnswered = safeCount(profile.getCorrectCount()) + safeCount(profile.getWrongCount());
        response.setTotalAnswered(totalAnswered);
        response.setTotalCorrect(safeCount(profile.getCorrectCount()));
        response.setTotalWrong(safeCount(profile.getWrongCount()));

        int realExamAnswered = practiceAnswerMapper.countAnsweredByQuestionSource(actualUserId, "real_exam", SESSION_LIMIT);
        int aiGeneratedAnswered = practiceAnswerMapper.countAnsweredByQuestionSource(actualUserId, "ai_generated", SESSION_LIMIT);
        response.setRealExamAnswered(realExamAnswered);
        response.setAiGeneratedAnswered(aiGeneratedAnswered);

        response.setRecommendations(buildRecommendations(profile, subjectRank, questionTypeRank));
        return response;
    }

    private List<String> buildRecommendations(UserProfileResponse profile,
                                              List<ProfileRankItem> subjectRank,
                                              List<ProfileRankItem> questionTypeRank) {
        List<String> recommendations = new ArrayList<>();
        if (profile == null) {
            recommendations.add("先完成几套练习，系统再生成你的画像。");
            return recommendations;
        }

        if (profile.getWeakSubject() != null && !profile.getWeakSubject().isBlank()) {
            recommendations.add("优先补 " + profile.getWeakSubject() + " 题目。");
        }
        if (profile.getWeakQuestionType() != null && !profile.getWeakQuestionType().isBlank()) {
            recommendations.add("集中练 " + profile.getWeakQuestionType() + " 题型。");
        }
        if (profile.getRecentAccuracy() != null && profile.getRecentAccuracy().doubleValue() < 60) {
            recommendations.add("最近正确率偏低，建议先看错题讲解再做同类题。");
        }
        if (subjectRank != null && !subjectRank.isEmpty()) {
            recommendations.add("当前错题最多科目是 " + subjectRank.get(0).getName() + "。");
        }
        if (questionTypeRank != null && !questionTypeRank.isEmpty()) {
            recommendations.add("当前错题最多题型是 " + questionTypeRank.get(0).getName() + "。");
        }
        if (recommendations.isEmpty()) {
            recommendations.add("继续保持当前节奏，系统会随练习动态更新你的画像。");
        }
        return recommendations;
    }

    private int safeCount(Integer value) {
        return value == null ? 0 : value;
    }

    private Long normalizeUserId(Long userId) {
        return userId == null || userId <= 0 ? DEFAULT_USER_ID : userId;
    }
}
