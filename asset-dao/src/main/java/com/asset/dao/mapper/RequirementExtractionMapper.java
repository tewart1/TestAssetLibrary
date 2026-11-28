package com.asset.dao.mapper;

import com.asset.dao.entity.RequirementExtractionEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * requirement_extraction 持久层。执行记录只增不改，无 update / delete。
 */
@Mapper
public interface RequirementExtractionMapper {

    int insert(RequirementExtractionEntity entity);

    /** 最近一次执行（含失败），无记录返回 null */
    RequirementExtractionEntity selectLatestByVersionId(@Param("documentVersionId") Long documentVersionId);
}
