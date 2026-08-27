package org.example.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.entity.GkPracticeSessionQuestion;

import java.util.List;

public interface GkPracticeSessionQuestionMapper {

    @Insert({
            "<script>",
            "insert into gk_practice_session_question (session_id, question_id, question_no) values",
            "<foreach collection='items' item='item' separator=','>",
            "(#{item.sessionId}, #{item.questionId}, #{item.questionNo})",
            "</foreach>",
            "</script>"
    })
    int insertBatch(@Param("items") List<GkPracticeSessionQuestion> items);

    @Select("select question_id from gk_practice_session_question where session_id = #{sessionId} order by question_no asc, id asc")
    List<Long> selectQuestionIdsBySessionId(@Param("sessionId") Long sessionId);

    @Select("select count(1) from gk_practice_session_question where session_id = #{sessionId} and question_id = #{questionId}")
    int countBySessionAndQuestion(@Param("sessionId") Long sessionId,
                                  @Param("questionId") Long questionId);
}
