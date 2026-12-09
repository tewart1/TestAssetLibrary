package com.asset.biz.common;

/**
 * 对象转换工具：层与层之间的入参 / 出参统一经此转换（Controller → Service、Service 内 BO 组装），
 * 非必要不使用 new 对象再逐个 set。
 *
 * <p>基于同名属性拷贝（getter/setter），目标类需提供无参构造与 setter
 * （lombok 类组合 @Data + @NoArgsConstructor + @AllArgsConstructor 即可）。
 * 嵌套集合元素类型不一致（如 List&lt;UncertaintyBO&gt; → List&lt;UncertaintyVO&gt;）无法自动处理，
 * 属于「必要」场景，允许手动转换。
 */
public final class BeanUtilX {

    private BeanUtilX() {
    }

    /**
     * 单对象转换：source 为 null 时返回 null。
     *
     * @param source      源对象
     * @param targetClass 目标类型（需无参构造 + setter）
     * @return 目标实例（同名属性浅拷贝）
     */
    public static <S, T> T map(S source, Class<T> targetClass) {
        if (source == null) {
            return null;
        }
        try {
            T target = targetClass.getDeclaredConstructor().newInstance();
            org.springframework.beans.BeanUtils.copyProperties(source, target);
            return target;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("对象转换失败：" + targetClass.getSimpleName(), e);
        }
    }

    /**
     * 列表转换：source 为 null 或空时返回空列表。
     *
     * @param source      源列表
     * @param targetClass 目标元素类型
     * @return 目标列表
     */
    public static <S, T> java.util.List<T> mapList(java.util.List<S> source, Class<T> targetClass) {
        if (source == null || source.isEmpty()) {
            return java.util.List.of();
        }
        return source.stream().map(item -> map(item, targetClass)).toList();
    }
}
