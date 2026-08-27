package org.example.dto.dashboard;

import lombok.Getter;
import lombok.Setter;
import org.example.dto.profile.ProfileRankItem;
import org.example.dto.profile.UserProfileResponse;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class DashboardResponse {

    private UserProfileResponse profile;

    private Integer totalAnswered;

    private Integer totalCorrect;

    private Integer totalWrong;

    private Integer aiGeneratedAnswered;

    private Integer realExamAnswered;

    private List<AccuracyTrendItem> accuracyTrend = new ArrayList<>();

    private List<ProfileRankItem> wrongSubjectRank = new ArrayList<>();

    private List<ProfileRankItem> wrongQuestionTypeRank = new ArrayList<>();

    private List<PracticeSessionSummary> recentSessions = new ArrayList<>();

    private List<String> recommendations = new ArrayList<>();
}
