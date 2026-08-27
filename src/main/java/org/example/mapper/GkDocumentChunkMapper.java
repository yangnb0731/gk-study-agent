package org.example.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.entity.GkDocumentChunk;

import java.util.List;

public interface GkDocumentChunkMapper {

    @Select("select id, document_id, chunk_no, chunk_content, milvus_point_id, created_at from gk_document_chunk where id = #{id}")
    GkDocumentChunk selectById(@Param("id") Long id);

    @Select("select id, document_id, chunk_no, chunk_content, milvus_point_id, created_at from gk_document_chunk where document_id = #{documentId} order by chunk_no asc, id asc")
    List<GkDocumentChunk> selectByDocumentId(@Param("documentId") Long documentId);

    @Select("select dc.id, dc.document_id, dc.chunk_no, dc.chunk_content, dc.milvus_point_id, dc.created_at, " +
            "d.title as document_title, d.source_path, d.doc_type " +
            "from gk_document_chunk dc join gk_document d on d.id = dc.document_id " +
            "where d.doc_type <> 'question' order by dc.id desc limit #{limit}")
    List<GkDocumentChunk> selectStudySearchCandidates(@Param("limit") Integer limit);

    @Select("select id, document_id, chunk_no, chunk_content, milvus_point_id, created_at from gk_document_chunk where document_id = #{documentId} and chunk_no = #{chunkNo} limit 1")
    GkDocumentChunk selectByDocumentIdAndChunkNo(@Param("documentId") Long documentId,
                                                 @Param("chunkNo") Integer chunkNo);

    @Select("select id, document_id, chunk_no, chunk_content, milvus_point_id, created_at from gk_document_chunk where milvus_point_id = #{milvusPointId}")
    GkDocumentChunk selectByMilvusPointId(@Param("milvusPointId") String milvusPointId);

    @Insert("insert into gk_document_chunk (document_id, chunk_no, chunk_content, milvus_point_id) " +
            "values (#{documentId}, #{chunkNo}, #{chunkContent}, #{milvusPointId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(GkDocumentChunk chunk);

    @Update("update gk_document_chunk set milvus_point_id = #{milvusPointId} where id = #{id}")
    int updateMilvusPointId(@Param("id") Long id, @Param("milvusPointId") String milvusPointId);

    @Delete("delete from gk_document_chunk where document_id = #{documentId}")
    int deleteByDocumentId(@Param("documentId") Long documentId);

    @Delete("delete from gk_document_chunk where document_id = #{documentId} and chunk_no = #{chunkNo}")
    int deleteByDocumentIdAndChunkNo(@Param("documentId") Long documentId,
                                     @Param("chunkNo") Integer chunkNo);
}
