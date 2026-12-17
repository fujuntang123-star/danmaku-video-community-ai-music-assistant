package com.ligg.utils;

/**
 * 当前线程的数据存取工具。
 * 在本项目的同步请求流程中，用于传递已经校验过的用户身份信息。
 */
public class ThreadLocalUtil {

    // 每个访问该对象的线程，都拥有各自独立保存的值
    private static final ThreadLocal<Object> THREAD_LOCAL =
            new ThreadLocal<>();

    /**
     * 获取当前线程保存的数据。
     * 调用方读取时使用的类型，应与存入的数据类型保持一致。
     */
    @SuppressWarnings("unchecked")
    public static <T> T get() {
        return (T) THREAD_LOCAL.get();
    }

    /**
     * 将数据保存到当前线程中。
     */
    public static void set(Object value) {
        THREAD_LOCAL.set(value);
    }

    /**
     * 清除当前线程保存的数据。
     * 后续由登录拦截器在请求处理完成后调用。
     */
    public static void remove() {
        THREAD_LOCAL.remove();
    }
}