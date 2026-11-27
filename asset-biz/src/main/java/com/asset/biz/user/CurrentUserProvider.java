package com.asset.biz.user;

/**
 * 替换点而非抽象层：只回答"我是谁"，不回答"我能否访问"。
 * 将来接入真实鉴权时新增实现并切换 Bean，Service 层不改。
 */
public interface CurrentUserProvider {

    /** 当前用户 id，用于 owner_id / create_by / update_by 等归属字段 */
    Long getUserId();

    /** 当前用户显示名 */
    String getUserName();
}
