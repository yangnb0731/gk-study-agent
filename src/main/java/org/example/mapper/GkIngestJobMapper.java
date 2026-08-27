package org.example.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.entity.GkIngestJob;

public interface GkIngestJobMapper {

    @Insert("insert into gk_ingest_job (job_key, file_name, file_path, doc_type, status, progress, retry_count) " +
            "values (#{jobKey}, #{fileName}, #{filePath}, #{docType}, #{status}, #{progress}, #{retryCount})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkIngestJob job);

    @Select("select id, job_key, file_name, file_path, doc_type, status, progress, retry_count, error_message, " +
            "created_at, updated_at, finished_at from gk_ingest_job where id = #{id}")
    GkIngestJob selectById(@Param("id") Long id);

    @Select("select id, job_key, file_name, file_path, doc_type, status, progress, retry_count, error_message, " +
            "created_at, updated_at, finished_at from gk_ingest_job where file_path = #{filePath} " +
            "and status in ('PENDING', 'PROCESSING', 'RETRY') order by id desc limit 1")
    GkIngestJob selectActiveByFilePath(@Param("filePath") String filePath);

    @Update("update gk_ingest_job set status = 'PROCESSING', progress = 10, error_message = null, " +
            "updated_at = current_timestamp where id = #{id} and status in ('PENDING', 'RETRY')")
    int claim(@Param("id") Long id);

    @Update("update gk_ingest_job set status = 'RETRY', error_message = 'PROCESSING lease expired', " +
            "updated_at = current_timestamp where id = #{id} and status = 'PROCESSING' " +
            "and updated_at < timestampadd(SECOND, -#{leaseSeconds}, current_timestamp)")
    int recoverExpiredLease(@Param("id") Long id, @Param("leaseSeconds") Integer leaseSeconds);

    @Update("update gk_ingest_job set status = 'SUCCESS', progress = 100, error_message = null, " +
            "finished_at = current_timestamp, updated_at = current_timestamp where id = #{id}")
    int markSuccess(@Param("id") Long id);

    @Update("update gk_ingest_job set status = #{status}, retry_count = retry_count + 1, " +
            "error_message = #{errorMessage}, updated_at = current_timestamp where id = #{id}")
    int markFailure(@Param("id") Long id,
                    @Param("status") String status,
                    @Param("errorMessage") String errorMessage);

    @Update("update gk_ingest_job set status = 'PENDING', progress = 0, error_message = null, " +
            "finished_at = null, updated_at = current_timestamp where id = #{id} and status in ('FAILED', 'DEAD')")
    int resetForRetry(@Param("id") Long id);
}
