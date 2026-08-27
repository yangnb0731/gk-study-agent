package org.example.mapper;

import org.example.dto.dashboard.AccuracyTrendItem;
import org.example.dto.profile.ProfileRankItem;
import org.example.dto.profile.ProfileStatsSummary;
import org.example.entity.GkPracticeAnswer;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface GkPracticeAnswerMapper {

    @Select("select id, session_id, question_id, user_answer, is_correct, answer_seconds, ai_feedback, answered_at from gk_practice_answer where id = #{id}")
    GkPracticeAnswer selectById(Long id);

    @Select("select id, session_id, question_id, user_answer, is_correct, answer_seconds, ai_feedback, answered_at from gk_practice_answer where session_id = #{sessionId} order by answered_at asc, id asc")
    List<GkPracticeAnswer> selectBySessionId(Long sessionId);

    @Select("select id, session_id, question_id, user_answer, is_correct, answer_seconds, ai_feedback, answered_at from gk_practice_answer where question_id = #{questionId} order by answered_at desc, id desc")
    List<GkPracticeAnswer> selectByQuestionId(Long questionId);

    @Insert("insert into gk_practice_answer (session_id, question_id, user_answer, is_correct, answer_seconds, ai_feedback) " +
            "values (#{sessionId}, #{questionId}, #{userAnswer}, #{isCorrect}, #{answerSeconds}, #{aiFeedback})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkPracticeAnswer answer);

    @Select("select count(1) from gk_practice_answer where question_id = #{questionId} and is_correct = 1")
    int countCorrectByQuestionId(Long questionId);

    @Select("select count(1) from gk_practice_answer where question_id = #{questionId} and is_correct = 0")
    int countWrongByQuestionId(Long questionId);

    @Select("select count(1) as total_count, " +
            "coalesce(sum(case when pa.is_correct = 1 then 1 else 0 end), 0) as correct_count, " +
            "coalesce(sum(case when pa.is_correct = 0 then 1 else 0 end), 0) as wrong_count " +
            "from gk_practice_answer pa " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id")
    ProfileStatsSummary selectStatsByRecentSessions(@Param("userId") Long userId,
                                                    @Param("sessionLimit") Integer sessionLimit);

    @Select("select count(1) as total_count, " +
            "coalesce(sum(case when t.is_correct = 1 then 1 else 0 end), 0) as correct_count, " +
            "coalesce(sum(case when t.is_correct = 0 then 1 else 0 end), 0) as wrong_count " +
            "from (" +
            "select pa.is_correct from gk_practice_answer pa " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id " +
            "order by pa.answered_at desc, pa.id desc" +
            ") t")
    ProfileStatsSummary selectRecentStatsByUserId(@Param("userId") Long userId,
                                                  @Param("sessionLimit") Integer sessionLimit);

    @Select("select q.subject as name, count(1) as wrong_count " +
            "from gk_practice_answer pa " +
            "join gk_practice_session ps on ps.id = pa.session_id " +
            "join gk_question q on q.id = pa.question_id " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id " +
            "where ps.user_id = #{userId} and pa.is_correct = 0 and q.subject is not null and q.subject <> '' " +
            "group by q.subject " +
            "order by wrong_count desc, q.subject asc " +
            "limit #{limit}")
    List<ProfileRankItem> selectWrongSubjectRank(@Param("userId") Long userId,
                                                 @Param("limit") Integer limit,
                                                 @Param("sessionLimit") Integer sessionLimit);

    @Select("select q.question_type as name, count(1) as wrong_count " +
            "from gk_practice_answer pa " +
            "join gk_practice_session ps on ps.id = pa.session_id " +
            "join gk_question q on q.id = pa.question_id " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id " +
            "where ps.user_id = #{userId} and pa.is_correct = 0 and q.question_type is not null and q.question_type <> '' " +
            "group by q.question_type " +
            "order by wrong_count desc, q.question_type asc " +
            "limit #{limit}")
    List<ProfileRankItem> selectWrongQuestionTypeRank(@Param("userId") Long userId,
                                                      @Param("limit") Integer limit,
                                                      @Param("sessionLimit") Integer sessionLimit);

    @Select("select date_format(date(pa.answered_at), '%Y-%m-%d') as stat_date, " +
            "count(1) as total_count, " +
            "coalesce(sum(case when pa.is_correct = 1 then 1 else 0 end), 0) as correct_count, " +
            "coalesce(sum(case when pa.is_correct = 0 then 1 else 0 end), 0) as wrong_count, " +
            "round(coalesce(sum(case when pa.is_correct = 1 then 1 else 0 end), 0) / count(1) * 100, 2) as accuracy " +
            "from gk_practice_answer pa " +
            "join gk_practice_session ps on ps.id = pa.session_id " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id " +
            "where ps.user_id = #{userId} " +
            "group by date_format(date(pa.answered_at), '%Y-%m-%d') " +
            "order by stat_date asc")
    List<AccuracyTrendItem> selectAccuracyTrend(@Param("userId") Long userId,
                                                @Param("days") Integer days,
                                                @Param("sessionLimit") Integer sessionLimit);

    @Select("select count(1) from gk_practice_answer pa " +
            "join gk_practice_session ps on ps.id = pa.session_id " +
            "join gk_question q on q.id = pa.question_id " +
            "join (select id from gk_practice_session where user_id = #{userId} and status = 'completed' order by finished_at desc, id desc limit #{sessionLimit}) recent_ps on recent_ps.id = pa.session_id " +
            "where ps.user_id = #{userId} and q.source_type = #{sourceType}")
    int countAnsweredByQuestionSource(@Param("userId") Long userId,
                                      @Param("sourceType") String sourceType,
                                      @Param("sessionLimit") Integer sessionLimit);
}
