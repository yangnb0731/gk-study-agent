package org.example.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.entity.GkOutboxEvent;

import java.util.List;

public interface GkOutboxEventMapper {

    @Insert("insert into gk_outbox_event (event_id, aggregate_type, aggregate_id, topic, tag, payload, status, retry_count, next_retry_at) " +
            "values (#{eventId}, #{aggregateType}, #{aggregateId}, #{topic}, #{tag}, #{payload}, #{status}, #{retryCount}, #{nextRetryAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkOutboxEvent event);

    @Select("select id, event_id, aggregate_type, aggregate_id, topic, tag, payload, status, retry_count, next_retry_at, created_at, sent_at " +
            "from gk_outbox_event where status in ('PENDING', 'RETRY', 'SENDING') and next_retry_at <= current_timestamp " +
            "order by id asc limit #{limit}")
    List<GkOutboxEvent> selectReadyEvents(@Param("limit") Integer limit);

    @Update("update gk_outbox_event set status = 'SENDING', next_retry_at = timestampadd(SECOND, 30, current_timestamp) " +
            "where id = #{id} and status in ('PENDING', 'RETRY', 'SENDING') and next_retry_at <= current_timestamp")
    int claimForSending(@Param("id") Long id);

    @Update("update gk_outbox_event set status = 'SENT', sent_at = current_timestamp where id = #{id} and status = 'SENDING'")
    int markSent(@Param("id") Long id);

    @Update("update gk_outbox_event set status = #{status}, retry_count = retry_count + 1, " +
            "next_retry_at = timestampadd(SECOND, #{delaySeconds}, current_timestamp) where id = #{id}")
    int markRetry(@Param("id") Long id,
                  @Param("status") String status,
                  @Param("delaySeconds") Integer delaySeconds);
}
