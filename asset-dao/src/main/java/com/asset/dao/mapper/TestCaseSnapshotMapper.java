package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseSnapshotEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * test_case_snapshot 持久层。快照只增不改，无 update / delete。
 */
@Mapper
public interface TestCaseSnapshotMapper {

    int insertBatch(@Param("items") List<TestCaseSnapshotEntity> items);

    /** 按批次查全部快照，seq 升序（发布结果展示 / 第 6 步索引同步消费） */
    List<TestCaseSnapshotEntity> selectByReleaseId(@Param("releaseId") Long releaseId);
}