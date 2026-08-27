package org.example.mapper;

import org.example.dto.dashboard.PracticeSessionSummary;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.entity.GkPracticeSession;

import java.time.LocalDateTime;
import java.util.List;

public interface GkPracticeSessionMapper {

    @Select("select id, user_id, session_type, status, started_at, finished_at from gk_practice_session where id = #{id}")
    GkPracticeSession selectById(Long id);

    @Select("select id, user_id, session_type, status, started_at, finished_at from gk_practice_session where user_id = #{userId} order by started_at desc, id desc")
    List<GkPracticeSession> selectByUserId(Long userId);

    @Select("select ps.id as session_id, ps.session_type as session_type, ps.status as status, ps.started_at as started_at, ps.finished_at as finished_at, " +
            "count(pa.id) as total_count, " +
            "coalesce(sum(case when pa.is_correct = 1 then 1 else 0 end), 0) as correct_count, " +
            "coalesce(sum(case when pa.is_correct = 0 then 1 else 0 end), 0) as wrong_count, " +
            "round(coalesce(sum(case when pa.is_correct = 1 then 1 else 0 end), 0) / nullif(count(pa.id), 0) * 100, 2) as accuracy, " +
            "timestampdiff(second, ps.started_at, coalesce(ps.finished_at, current_timestamp)) as duration_seconds " +
            "from gk_practice_session ps " +
            "left join gk_practice_answer pa on pa.session_id = ps.id " +
            "where ps.user_id = #{userId} and ps.status = 'completed' " +
            "group by ps.id, ps.session_type, ps.status, ps.started_at, ps.finished_at " +
            "order by ps.started_at desc, ps.id desc " +
            "limit #{limit}")
    List<PracticeSessionSummary> selectRecentSummariesByUserId(@Param("userId") Long userId,
                                                               @Param("limit") Integer limit);

    @Select("select count(1) from gk_practice_session where user_id = #{userId} and status = 'completed'")
    int countByUserId(Long userId);

    @Insert("insert into gk_practice_session (user_id, session_type, status) values (#{userId}, #{sessionType}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkPracticeSession session);

    @Update("update gk_practice_session set status = #{status}, finished_at = #{finishedAt} where id = #{id}")
    int updateStatusAndFinishedAt(@Param("id") Long id,
                                  @Param("status") String status,
                                  @Param("finishedAt") LocalDateTime finishedAt);
}
