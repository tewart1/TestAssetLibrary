package com.asset.dao.mapper;

import com.asset.dao.entity.TestCaseReleaseEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * test_case_release 持久层。发布批次只增不改，无 update / delete。
 */
@Mapper
public interface TestCaseReleaseMapper {

    int insert(TestCaseReleaseEntity release);

    /** 当前生效批次 = release_no 最大者；从未发布返回 null */
    TestCaseReleaseEntity selectCurrentByVersionId(@Param("documentVersionId") Long documentVersionId);

    /** 幂等 / 重复发布检测：一条审核记录至多消费一次 */
    TestCaseReleaseEntity selectByReviewRecordId(@Param("reviewRecordId") Long reviewRecordId);
}