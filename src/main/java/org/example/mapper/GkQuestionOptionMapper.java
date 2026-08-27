package org.example.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.example.entity.GkQuestionOption;

import java.util.List;

public interface GkQuestionOptionMapper {

    @Select("select id, question_id, option_key, option_text, is_correct, sort_order from gk_question_option where question_id = #{questionId} order by sort_order asc, id asc")
    List<GkQuestionOption> selectByQuestionId(Long questionId);

    @Insert("insert into gk_question_option (question_id, option_key, option_text, is_correct, sort_order) values (#{questionId}, #{optionKey}, #{optionText}, #{isCorrect}, #{sortOrder})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkQuestionOption option);

    @Insert({
            "<script>",
            "insert into gk_question_option (question_id, option_key, option_text, is_correct, sort_order) values",
            "<foreach collection='options' item='item' separator=','>",
            "(#{item.questionId}, #{item.optionKey}, #{item.optionText}, #{item.isCorrect}, #{item.sortOrder})",
            "</foreach>",
            "</script>"
    })
    int insertBatch(@Param("options") List<GkQuestionOption> options);

    @Delete("delete from gk_question_option where question_id = #{questionId}")
    int deleteByQuestionId(Long questionId);
}
