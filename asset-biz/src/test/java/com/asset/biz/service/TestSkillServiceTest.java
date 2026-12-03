package com.asset.biz.service;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.param.TestSkillSaveParam;
import com.asset.biz.service.impl.TestSkillServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.TestSkillEntity;
import com.asset.dao.mapper.TestSkillMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测试规范纯提示词模式：active 列表 / 详情查询、创建（重名拒绝）、
 * 编辑（新版本 + 旧版本退出 latest）、停用。
 */
class TestSkillServiceTest {

    private TestSkillMapper mapper;
    private TestSkillService service;

    @BeforeEach
    void setUp() {
        mapper = mock(TestSkillMapper.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new TestSkillServiceImpl(mapper, currentUser, tx);
    }

    private TestSkillEntity entity() {
        TestSkillEntity entity = new TestSkillEntity();
        entity.setId(1L);
        entity.setName("通用功能需求测试规范");
        entity.setDescription("功能类规范");
        entity.setStatus("ACTIVE");
        entity.setContentJson("{\"prompt\":\"自定义提示词\"}");
        entity.setVersionNo(1);
        entity.setIsLatest(1);
        return entity;
    }

    private TestSkillSaveParam param(String name, String prompt) {
        TestSkillSaveParam p = new TestSkillSaveParam();
        p.setName(name);
        p.setDescription("功能类规范");
        p.setPrompt(prompt);
        return p;
    }

    /** 插入 mock：回填自增主键并留存插入实体，供详情查询回读 */
    private AtomicReference<TestSkillEntity> stubInsert() {
        AtomicReference<TestSkillEntity> saved = new AtomicReference<>();
        when(mapper.insert(any(TestSkillEntity.class))).thenAnswer(inv -> {
            TestSkillEntity e = inv.getArgument(0);
            e.setId(100L);
            saved.set(e);
            return 1;
        });
        return saved;
    }

    @Test
    @DisplayName("查询 active 规范列表并反序列化纯提示词内容")
    void listActive() {
        when(mapper.selectActiveList()).thenReturn(List.of(entity()));

        List<TestSkillBO> bos = service.listActive();

        assertEquals(1, bos.size());
        assertEquals("自定义提示词", bos.get(0).getContent().getPrompt());
    }

    @Test
    @DisplayName("查询 active 指定规范成功")
    void getActiveByIdOrThrow() {
        when(mapper.selectActiveById(1L)).thenReturn(entity());

        TestSkillBO bo = service.getActiveByIdOrThrow(1L);

        assertEquals(1L, bo.getId());
        assertEquals(1, bo.getVersionNo());
        assertEquals("自定义提示词", bo.getContent().getPrompt());
    }

    @Test
    @DisplayName("查询不存在或未启用规范抛 TEST_SKILL_NOT_FOUND")
    void activeNotFound() {
        when(mapper.selectActiveById(99L)).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> service.getActiveByIdOrThrow(99L));
        assertEquals(ErrorCodes.TEST_SKILL_NOT_FOUND, e.getCode());
    }

    @Test
    @DisplayName("创建成功：v1、is_latest=1、prompt 落 content_json")
    void create() {
        AtomicReference<TestSkillEntity> saved = stubInsert();
        when(mapper.selectByName("登录安全规范")).thenReturn(List.of());
        when(mapper.selectById(any())).thenAnswer(inv -> saved.get());

        TestSkillBO bo = service.create(param("登录安全规范", "只设计异常路径"));

        ArgumentCaptor<TestSkillEntity> captor = ArgumentCaptor.forClass(TestSkillEntity.class);
        verify(mapper).insert(captor.capture());
        assertEquals("ACTIVE", captor.getValue().getStatus());
        assertEquals(1, captor.getValue().getVersionNo());
        assertEquals(1, captor.getValue().getIsLatest());
        assertEquals(1L, captor.getValue().getCreateBy());
        assertTrue(captor.getValue().getContentJson().contains("只设计异常路径"));
        assertEquals(100L, bo.getId());
        assertEquals("只设计异常路径", bo.getContent().getPrompt());
    }

    @Test
    @DisplayName("创建重名抛 TEST_SKILL_NAME_DUPLICATED，不落库")
    void createDuplicated() {
        when(mapper.selectByName("通用功能需求测试规范")).thenReturn(List.of(entity()));

        BizException e = assertThrows(BizException.class,
                () -> service.create(param("通用功能需求测试规范", "任意提示词")));

        assertEquals(ErrorCodes.TEST_SKILL_NAME_DUPLICATED, e.getCode());
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("创建名称空白抛 PARAM_INVALID")
    void createBlankName() {
        for (String name : new String[]{null, " ", ""}) {
            BizException e = assertThrows(BizException.class,
                    () -> service.create(param(name, "任意提示词")));
            assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        }
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("编辑成功：v+1 新版本行，旧版本行先退出 latest")
    void update() {
        AtomicReference<TestSkillEntity> saved = new AtomicReference<>();
        when(mapper.selectById(any())).thenAnswer(inv -> {
            Long id = (Long) inv.getArgument(0);
            return id != null && id.equals(1L) ? entity() : saved.get();
        });
        when(mapper.insert(any(TestSkillEntity.class))).thenAnswer(inv -> {
            TestSkillEntity e = inv.getArgument(0);
            e.setId(101L);
            saved.set(e);
            return 1;
        });

        TestSkillBO bo = service.update(1L, param("通用功能需求测试规范", "更新后的提示词"));

        InOrder order = inOrder(mapper);
        order.verify(mapper).clearLatestByName("通用功能需求测试规范");
        ArgumentCaptor<TestSkillEntity> captor = ArgumentCaptor.forClass(TestSkillEntity.class);
        order.verify(mapper).insert(captor.capture());
        assertEquals(2, captor.getValue().getVersionNo());
        assertEquals(1, captor.getValue().getIsLatest());
        assertEquals(2, bo.getVersionNo());
        assertEquals("更新后的提示词", bo.getContent().getPrompt());
    }

    @Test
    @DisplayName("编辑改名撞已有规范名抛 TEST_SKILL_NAME_DUPLICATED")
    void updateRenameDuplicated() {
        when(mapper.selectById(1L)).thenReturn(entity());
        when(mapper.selectByName("登录安全规范")).thenReturn(List.of(entity()));

        BizException e = assertThrows(BizException.class,
                () -> service.update(1L, param("登录安全规范", "任意提示词")));

        assertEquals(ErrorCodes.TEST_SKILL_NAME_DUPLICATED, e.getCode());
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("编辑不存在规范抛 TEST_SKILL_NOT_FOUND")
    void updateNotFound() {
        when(mapper.selectById(99L)).thenReturn(null);

        BizException e = assertThrows(BizException.class,
                () -> service.update(99L, param("任意规范", "任意提示词")));

        assertEquals(ErrorCodes.TEST_SKILL_NOT_FOUND, e.getCode());
    }

    @Test
    @DisplayName("详情：不限 active，prompt 可回填编辑")
    void getDetail() {
        when(mapper.selectById(1L)).thenReturn(entity());

        TestSkillBO bo = service.getDetail(1L);

        assertEquals(1L, bo.getId());
        assertEquals("自定义提示词", bo.getContent().getPrompt());
    }

    @Test
    @DisplayName("停用：status → INACTIVE")
    void disable() {
        when(mapper.selectById(1L)).thenReturn(entity());

        service.disable(1L);

        verify(mapper).disableById(1L);
    }

    @Test
    @DisplayName("停用不存在规范抛 TEST_SKILL_NOT_FOUND")
    void disableNotFound() {
        when(mapper.selectById(99L)).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> service.disable(99L));

        assertEquals(ErrorCodes.TEST_SKILL_NOT_FOUND, e.getCode());
        verify(mapper, never()).disableById(any());
    }
}
