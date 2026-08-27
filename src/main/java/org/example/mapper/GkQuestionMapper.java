package org.example.mapper;

import org.example.entity.GkQuestion;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface GkQuestionMapper {

    @Select("select id, source_type, subject, question_type, year, question_tag, difficulty, stem, stem_hash, analysis, milvus_point_id, created_at, updated_at from gk_question where id = #{id}")
    GkQuestion selectById(Long id);

    @Select({
            "<script>",
            "select id, source_type, subject, question_type, year, question_tag, difficulty, stem, stem_hash, analysis, milvus_point_id, created_at, updated_at",
            "from gk_question",
            "<where>",
            "<if test='sourceType != null and sourceType != \"\"'>source_type = #{sourceType}</if>",
            "<if test='subject != null and subject != \"\"'>and subject = #{subject}</if>",
            "<if test='questionType != null and questionType != \"\"'>and question_type = #{questionType}</if>",
            "</where>",
            "order by year desc, id desc",
            "limit #{limit}",
            "</script>"
    })
    List<GkQuestion> selectRecentQuestions(@Param("sourceType") String sourceType,
                                           @Param("subject") String subject,
                                           @Param("questionType") String questionType,
                                           @Param("limit") Integer limit);

    @Select({
            "<script>",
            "select id, source_type, subject, question_type, year, question_tag, difficulty, stem, stem_hash, analysis, milvus_point_id, created_at, updated_at",
            "from gk_question",
            "<where>",
            "<if test='sourceType != null and sourceType != \"\"'>and source_type = #{sourceType}</if>",
            "<if test='subject != null and subject != \"\"'>and subject = #{subject}</if>",
            "<if test='questionType != null and questionType != \"\"'>and question_type = #{questionType}</if>",
            "<if test='year != null'>and year = #{year}</if>",
            "<if test='questionTag != null and questionTag != \"\"'>and question_tag like concat('%', #{questionTag}, '%')</if>",
            "</where>",
            "order by year desc, updated_at desc, id desc",
            "limit #{limit}",
            "</script>"
    })
    List<GkQuestion> selectByFilters(@Param("sourceType") String sourceType,
                                     @Param("subject") String subject,
                                     @Param("questionType") String questionType,
                                     @Param("year") Integer year,
                                     @Param("questionTag") String questionTag,
                                     @Param("limit") Integer limit);

    @Select({
            "<script>",
            "select id, source_type, subject, question_type, year, question_tag, difficulty, stem, stem_hash, analysis, milvus_point_id, created_at, updated_at",
            "from gk_question",
            "where stem_hash = #{stemHash}",
            "limit 1",
            "</script>"
    })
    GkQuestion selectByStemHash(@Param("stemHash") String stemHash);

    @Insert("insert into gk_question (source_type, subject, question_type, year, question_tag, difficulty, stem, stem_hash, analysis, milvus_point_id) " +
            "values (#{sourceType}, #{subject}, #{questionType}, #{year}, #{questionTag}, #{difficulty}, #{stem}, #{stemHash}, #{analysis}, #{milvusPointId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkQuestion question);

    @Update("update gk_question set source_type = #{sourceType}, subject = #{subject}, question_type = #{questionType}, year = #{year}, question_tag = #{questionTag}, " +
            "difficulty = #{difficulty}, stem = #{stem}, stem_hash = #{stemHash}, analysis = #{analysis}, milvus_point_id = #{milvusPointId}, updated_at = current_timestamp where id = #{id}")
    int update(GkQuestion question);
}
