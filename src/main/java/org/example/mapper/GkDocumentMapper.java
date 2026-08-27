package org.example.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.entity.GkDocument;

import java.util.List;

public interface GkDocumentMapper {

    @Select("select id, doc_type, title, subject, source_file_name, source_path, content, summary, milvus_point_id, created_at, updated_at from gk_document where id = #{id}")
    GkDocument selectById(@Param("id") Long id);

    @Select("select id, doc_type, title, subject, source_file_name, source_path, content, summary, milvus_point_id, created_at, updated_at from gk_document where milvus_point_id = #{milvusPointId}")
    GkDocument selectByMilvusPointId(@Param("milvusPointId") String milvusPointId);

    @Select("select id, doc_type, title, subject, source_file_name, source_path, content, summary, milvus_point_id, created_at, updated_at from gk_document where source_path = #{sourcePath} order by id desc limit 1")
    GkDocument selectBySourcePath(@Param("sourcePath") String sourcePath);

    @Select({
            "<script>",
            "select id, doc_type, title, subject, source_file_name, source_path, content, summary, milvus_point_id, created_at, updated_at",
            "from gk_document",
            "<where>",
            "<if test='docType != null and docType != \"\"'>doc_type = #{docType}</if>",
            "<if test='subject != null and subject != \"\"'>and subject = #{subject}</if>",
            "</where>",
            "order by updated_at desc, id desc",
            "limit #{limit}",
            "</script>"
    })
    List<GkDocument> selectRecentDocuments(@Param("docType") String docType,
                                           @Param("subject") String subject,
                                           @Param("limit") Integer limit);

    @Insert("insert into gk_document (doc_type, title, subject, source_file_name, source_path, content, summary, milvus_point_id) " +
            "values (#{docType}, #{title}, #{subject}, #{sourceFileName}, #{sourcePath}, #{content}, #{summary}, #{milvusPointId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkDocument document);

    @Update("update gk_document set doc_type = #{docType}, title = #{title}, subject = #{subject}, source_file_name = #{sourceFileName}, " +
            "source_path = #{sourcePath}, content = #{content}, summary = #{summary}, milvus_point_id = #{milvusPointId}, updated_at = current_timestamp where id = #{id}")
    int update(GkDocument document);

    @Update("update gk_document set milvus_point_id = #{milvusPointId}, updated_at = current_timestamp where id = #{id}")
    int updateMilvusPointId(@Param("id") Long id, @Param("milvusPointId") String milvusPointId);
}
