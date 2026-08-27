package org.example.service;

import org.example.dto.profile.ProfileRankItem;
import org.example.dto.profile.ProfileStatsSummary;
import org.example.dto.profile.UserProfileResponse;
import org.example.entity.GkUserProfile;
import org.example.mapper.GkPracticeAnswerMapper;
import org.example.mapper.GkUserProfileMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class UserProfileService {

    private static final Logger logger = LoggerFactory.getLogger(UserProfileService.class);
    private static final Long DEFAULT_USER_ID = 1L;
    private static final int RECENT_WINDOW_SIZE = 5;

    @Autowired
    private GkUserProfileMapper userProfileMapper;

    @Autowired
    private GkPracticeAnswerMapper practiceAnswerMapper;

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(Long userId) {
        Long actualUserId = normalizeUserId(userId);
        GkUserProfile profile = userProfileMapper.selectByUserId(actualUserId);
        return toResponse(actualUserId, profile);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserProfileResponse refreshProfile(Long userId) {
        Long actualUserId = normalizeUserId(userId);
        ProfileSnapshot snapshot = collectSnapshot(actualUserId);
        GkUserProfile profile = userProfileMapper.selectByUserId(actualUserId);
        boolean exists = profile != null;
        if (profile == null) {
            profile = new GkUserProfile();
            profile.setUserId(actualUserId);
        }

        profile.setWeakSubject(snapshot.weakSubject);
        profile.setWeakTopic(snapshot.weakQuestionType);
        profile.setRecentAccuracy(snapshot.recentAccuracy);
        profile.setWrongCount(snapshot.wrongCount);
        profile.setCorrectCount(snapshot.correctCount);
        if (profile.getTargetExam() == null) {
            profile.setTargetExam("公考");
        }
        if (profile.getCurrentStage() == null) {
            profile.setCurrentStage("练习中");
        }
        if (profile.getTargetRegion() == null) {
            profile.setTargetRegion("");
        }
        if (profile.getTargetPosition() == null) {
            profile.setTargetPosition("");
        }
        if (!exists) {
            userProfileMapper.insert(profile);
        } else {
            userProfileMapper.update(profile);
        }

        logger.info("用户画像已刷新, userId={}, correct={}, wrong={}", actualUserId, profile.getCorrectCount(), profile.getWrongCount());
        return toResponse(actualUserId, profile, snapshot.weakQuestionType);
    }

    private ProfileSnapshot collectSnapshot(Long userId) {
        ProfileStatsSummary recentStats = practiceAnswerMapper.selectStatsByRecentSessions(userId, RECENT_WINDOW_SIZE);
        List<ProfileRankItem> subjectRanks = practiceAnswerMapper.selectWrongSubjectRank(userId, 1, RECENT_WINDOW_SIZE);
        List<ProfileRankItem> questionTypeRanks = practiceAnswerMapper.selectWrongQuestionTypeRank(userId, 1, RECENT_WINDOW_SIZE);

        ProfileSnapshot snapshot = new ProfileSnapshot();
        snapshot.correctCount = safeCount(recentStats == null ? null : recentStats.getCorrectCount());
        snapshot.wrongCount = safeCount(recentStats == null ? null : recentStats.getWrongCount());
        snapshot.recentAccuracy = calcAccuracy(recentStats);
        snapshot.weakSubject = firstName(subjectRanks);
        snapshot.weakQuestionType = firstName(questionTypeRanks);
        return snapshot;
    }

    private UserProfileResponse toResponse(Long userId, GkUserProfile profile) {
        return toResponse(userId, profile, profile == null ? null : profile.getWeakTopic());
    }

    private UserProfileResponse toResponse(Long userId, GkUserProfile profile, String weakQuestionType) {
        UserProfileResponse response = new UserProfileResponse();
        response.setUserId(userId);
        if (profile != null) {
            response.setTargetExam(profile.getTargetExam());
            response.setTargetRegion(profile.getTargetRegion());
            response.setTargetPosition(profile.getTargetPosition());
            response.setCurrentStage(profile.getCurrentStage());
            response.setWeakSubject(profile.getWeakSubject());
            response.setWeakQuestionType(weakQuestionType == null || weakQuestionType.isBlank() ? profile.getWeakTopic() : weakQuestionType);
            response.setRecentAccuracy(profile.getRecentAccuracy());
            response.setWrongCount(profile.getWrongCount());
            response.setCorrectCount(profile.getCorrectCount());
            response.setUpdatedAt(profile.getUpdatedAt());
        }
        response.setProfileDescription(buildDescription(response));
        return response;
    }

    private String buildDescription(UserProfileResponse profile) {
        StringBuilder builder = new StringBuilder();
        if (profile.getWeakSubject() != null && !profile.getWeakSubject().isBlank()) {
            builder.append(profile.getWeakSubject());
        }
        if (profile.getWeakQuestionType() != null && !profile.getWeakQuestionType().isBlank()) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(profile.getWeakQuestionType());
        }
        if (builder.length() > 0) {
            builder.append("薄弱");
        } else {
            builder.append("暂无明显薄弱项");
        }
        if (profile.getRecentAccuracy() != null) {
            builder.append("，最近正确率").append(profile.getRecentAccuracy()).append('%');
        }
        return builder.toString();
    }

    private BigDecimal calcAccuracy(ProfileStatsSummary stats) {
        if (stats == null || stats.getTotalCount() == null || stats.getTotalCount() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        int correct = safeCount(stats.getCorrectCount());
        return BigDecimal.valueOf(correct)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(stats.getTotalCount()), 2, RoundingMode.HALF_UP);
    }

    private String firstName(List<ProfileRankItem> ranks) {
        if (ranks == null || ranks.isEmpty() || ranks.get(0) == null) {
            return null;
        }
        return ranks.get(0).getName();
    }

    private int safeCount(Integer value) {
        return value == null ? 0 : value;
    }

    private Long normalizeUserId(Long userId) {
        return userId == null || userId <= 0 ? DEFAULT_USER_ID : userId;
    }

    private static class ProfileSnapshot {
        private String weakSubject;
        private String weakQuestionType;
        private BigDecimal recentAccuracy = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        private int wrongCount;
        private int correctCount;
    }
}
