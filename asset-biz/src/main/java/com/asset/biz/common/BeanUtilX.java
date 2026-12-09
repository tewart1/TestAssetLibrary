package com.asset.biz.common;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * 对象转换工具：层与层之间的入参 / 出参统一经此转换（Controller → Service、Service 内 BO 组装），
 * 非必要不使用 new 对象再逐个 set。
 *
 * <p>基于同名属性拷贝（getter/setter），目标类需提供无参构造与 setter（lombok 类组合 @Data 即可）。
 * 同名拷贝覆盖不到的差异字段，通过 BiConsumer 回调补充，不回退到逐字段 set。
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
     * 单对象转换（构造器版）：source 为 null 时返回 null。
     *
     * @param source         源对象
     * @param targetSupplier 目标对象构造（如 Target::new）
     * @return 目标实例
     */
    public static <S, T> T map(S source, Supplier<T> targetSupplier) {
        return map(source, targetSupplier, (s, t) -> {
        });
    }

    /**
     * 单对象转换（带差异字段回调）：同名属性拷贝后，由 customizer 补充同名拷贝覆盖不到的字段。
     *
     * @param source         源对象，为 null 时返回 null
     * @param targetSupplier 目标对象构造（如 Target::new）
     * @param customizer     差异字段补充回调（source, target）
     * @return 目标实例
     */
    public static <S, T> T map(S source, Supplier<T> targetSupplier, BiConsumer<S, T> customizer) {
        if (source == null) {
            return null;
        }
        T target = targetSupplier.get();
        org.springframework.beans.BeanUtils.copyProperties(source, target);
        customizer.accept(source, target);
        return target;
    }

    /**
     * 列表转换：source 为 null 或空时返回空列表。
     *
     * @param source      源列表
     * @param targetClass 目标元素类型
     * @return 目标列表
     */
    public static <S, T> List<T> mapList(List<S> source, Class<T> targetClass) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream().map(item -> map(item, targetClass)).toList();
    }

    /**
     * 列表转换（构造器版）：source 为 null 或空时返回空列表。
     *
     * @param source         源列表
     * @param targetSupplier 目标元素构造（如 Target::new）
     * @return 目标列表
     */
    public static <S, T> List<T> mapList(List<S> source, Supplier<T> targetSupplier) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream().map(item -> map(item, targetSupplier, (s, t) -> {
        })).toList();
    }

    /**
     * 列表转换（带差异字段回调）：逐条同名拷贝后由 customizer 补充差异字段。
     *
     * @param source         源列表，为 null 或空时返回空列表
     * @param targetSupplier 目标元素构造（如 Target::new）
     * @param customizer     差异字段补充回调（sourceItem, targetItem）
     * @return 目标列表
     */
    public static <S, T> List<T> mapList(List<S> source, Supplier<T> targetSupplier,
                                         BiConsumer<S, T> customizer) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream().map(item -> map(item, targetSupplier, customizer)).toList();
    }
}
