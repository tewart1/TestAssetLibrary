package com.asset.dao.mapper;

import com.asset.dao.entity.RequirementItemEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * requirement_item 持久层。重跑提取 = 事务内 deleteByVersion + insertBatch，
 * 有意不提供单条 update：需求条目随版本整体替换，不做逐条编辑。
 */
@Mapper
public interface RequirementItemMapper {

    /** 批量插入一个版本的全部需求条目 */
    int insertBatch(@Param("items") List<RequirementItemEntity> items);

    /** 整版本删除（重跑替换的前半步） */
    int deleteByVersionId(@Param("documentVersionId") Long documentVersionId);

    /** 按版本查询，seq 升序 */
    List<RequirementItemEntity> selectByVersionId(@Param("documentVersionId") Long documentVersionId);
}
