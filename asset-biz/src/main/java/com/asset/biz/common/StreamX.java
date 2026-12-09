package com.asset.biz.common;

import java.util.Collection;
import java.util.stream.Stream;

/**
 * 集合 stream 统一入口：null 安全，集合为 null 时返回空流，
 * 业务代码统一写 StreamX.of(collection).map(...) 而非 collection.stream()（防 NPE）。
 */
public final class StreamX {

    private StreamX() {
    }

    /**
     * null 安全地获取集合流。
     *
     * @param collection 集合，可为 null
     * @return 集合流；collection 为 null 时返回空流
     */
    public static <T> Stream<T> of(Collection<T> collection) {
        return collection == null ? Stream.empty() : collection.stream();
    }
}
