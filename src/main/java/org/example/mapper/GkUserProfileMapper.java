package org.example.mapper;

import org.example.entity.GkUserProfile;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface GkUserProfileMapper {

    @Select("select user_id, target_exam, target_region, target_position, current_stage, weak_subject, weak_topic, recent_accuracy, wrong_count, correct_count, updated_at from gk_user_profile where user_id = #{userId}")
    GkUserProfile selectByUserId(Long userId);

    @Insert("insert into gk_user_profile (user_id, target_exam, target_region, target_position, current_stage, weak_subject, weak_topic, recent_accuracy, wrong_count, correct_count) " +
            "values (#{userId}, #{targetExam}, #{targetRegion}, #{targetPosition}, #{currentStage}, #{weakSubject}, #{weakTopic}, #{recentAccuracy}, #{wrongCount}, #{correctCount})")
    int insert(GkUserProfile profile);

    @Update("update gk_user_profile set target_exam = #{targetExam}, target_region = #{targetRegion}, target_position = #{targetPosition}, current_stage = #{currentStage}, " +
            "weak_subject = #{weakSubject}, weak_topic = #{weakTopic}, recent_accuracy = #{recentAccuracy}, wrong_count = #{wrongCount}, correct_count = #{correctCount}, " +
            "updated_at = current_timestamp where user_id = #{userId}")
    int update(GkUserProfile profile);
}
