/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.asialjim.sensitive4j.mask;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 脱敏处理器。
 *
 * <h2>默认行为</h2>
 *
 * <p>保留前 {@link SensitiveType#prefix()} 位与后 {@link SensitiveType#suffix()} 位，
 * 中间全部替换成 {@code *}。长度不足以同时保留前后时保守地全遮——宁可少展示，
 * 不要因为"太短就原样返回"而泄露。
 *
 * <h2>特例</h2>
 *
 * <p>子类覆盖 {@link #function()} 处理自己类型的例外：邮箱保留完整域名、
 * 两字中文姓名只留首字、银行卡按 4 位分组打码。
 *
 * <h2>注册表</h2>
 *
 * <p>构造器把自身注册进 {@link #holder}——加一个 {@code SensitiveType} 值就自动可用，
 * 不需要在任何清单里登记。代价是处理器类必须被加载，所以引入 {@code sensitive4j-json}
 * 或 {@code sensitive4j-spring} 时会触发一次全量扫描。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public abstract class SensitiveHandler {

    private static final Logger log = LoggerFactory.getLogger(SensitiveHandler.class);

    /**
     * 正则字符串 → 已编译 {@link Pattern}，避免每次脱敏都重新编译。
     */
    private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

    /**
     * 全局注册表，由子类构造器填充。
     */
    public static final Holder holder = new Holder();

    protected SensitiveHandler() {
        holder.register(this);
    }

    /**
     * 本处理器负责的类型。
     *
     * @return 类型
     */
    public abstract SensitiveType type();

    /**
     * 脱敏函数。
     *
     * <p>子类按需覆盖。默认实现是"保留前 N 后 N，中间打星"。
     *
     * @return 脱敏函数
     */
    public Function<String, String> function() {
        SensitiveType type = type();
        return source -> maskMiddle(source, type.prefix(), type.suffix());
    }

    /**
     * 按类型的内置参数脱敏。
     *
     * @param type   类型
     * @param source 原始值
     * @return 脱敏后的值；{@code null} 原样返回
     */
    public static String mask(SensitiveType type, String source) {
        Objects.requireNonNull(type, "type 不能为空");

        SensitiveHandler handler = holder.handlerOf(type);
        Function<String, String> function = Objects.isNull(handler)
                ? source0 -> maskMiddle(source0, type.prefix(), type.suffix())
                : handler.function();

        return mask(source, type.prefix(), type.suffix(),
                type.regex(), type.matchRequired(), function);
    }

    /**
     * 脱敏，参数全部显式给出。
     *
     * @param source   原始值
     * @param prefix   保留前几位
     * @param suffix   保留后几位
     * @param regex    校验正则，空串表示不校验
     * @param match    是否强制校验
     * @param function 脱敏函数
     * @return 脱敏后的值
     */
    public static String mask(String source, int prefix, int suffix,
                              String regex, boolean match, Function<String, String> function) {

        Objects.requireNonNull(function, "function 不能为空");

        if (Objects.isNull(source) || source.isEmpty())
            return source;

        if (match && !matches(source, regex)) {
            // 校验不过就原样返回：给一个明显不是手机号的串打码，
            // 既没有展示价值，又掩盖了数据本身的问题
            if (log.isDebugEnabled())
                log.debug("[sensitive]-脱敏-校验不通过，原样返回 regex={}", regex);
            return source;
        }

        return function.apply(source);
    }

    /**
     * 保留前 {@code prefix} 位与后 {@code suffix} 位，中间打星。
     *
     * <p>公开是因为 {@code sensitive4j-jackson} 处理
     * {@link SensitiveType#Customer} 时要直接用它——那种类型的保留位数来自注解，
     * 不是枚举常量，走不了 {@link #mask(SensitiveType, String)} 那条路。
     *
     * @param source 原始值
     * @param prefix 保留前几位
     * @param suffix 保留后几位
     * @return 脱敏后的值
     */
    public static String maskMiddle(String source, int prefix, int suffix) {
        if (Objects.isNull(source) || source.isEmpty())
            return source;

        int length = source.length();
        int keep = Math.max(0, prefix) + Math.max(0, suffix);

        // 长度不足以同时保留前后时全遮——宁可少展示
        if (length <= keep)
            return repeat(length);

        StringBuilder sb = new StringBuilder(length);
        sb.append(source, 0, Math.max(0, prefix));
        sb.append(repeat(length - keep));
        sb.append(source, length - Math.max(0, suffix), length);

        return sb.toString();
    }

    /**
     * @param count 个数
     * @return 指定个数的星号
     */
    protected static String repeat(int count) {
        return count <= 0 ? "" : "*".repeat(count);
    }

    /**
     * 正则校验。
     *
     * @param source 待校验值
     * @param regex  正则，空串表示不校验
     * @return 匹配返回 {@code true}
     */
    protected static boolean matches(String source, String regex) {
        if (Objects.isNull(regex) || regex.isEmpty())
            return true;

        try {
            return PATTERNS
                    .computeIfAbsent(regex, Pattern::compile)
                    .matcher(source)
                    .matches();
        } catch (RuntimeException e) {
            // 正则本身写错时不该让脱敏失败——那会把一个展示问题升级成服务故障
            log.warn("[sensitive]-脱敏-正则无效 regex={} message={}", regex, e.getMessage());
            return true;
        }
    }

    /**
     * 处理器注册表。
     */
    public static final class Holder {

        // 用 ConcurrentHashMap 而不是 EnumMap：注册发生在类加载期（可能有多个线程
        // 同时触发不同 handler 的静态初始化），读取发生在运行期，EnumMap 不是线程安全的
        private final Map<SensitiveType, SensitiveHandler> handlers =
                new ConcurrentHashMap<>();

        private Holder() {
        }

        /**
         * 注册。
         *
         * @param handler 处理器
         */
        public void register(SensitiveHandler handler) {
            SensitiveHandler existing = this.handlers.put(handler.type(), handler);

            if (Objects.nonNull(existing) && log.isDebugEnabled())
                log.debug("[sensitive]-注册-{} 覆盖了 {}", handler.type(),
                        existing.getClass().getSimpleName());
        }

        /**
         * 取处理器。
         *
         * <p><b>找不到时按命名约定主动加载</b>：{@code ChineseMobilePhone} 对应
         * {@code ChineseMobilePhoneSensitiveHandler}。不这么做的话，使用方只引
         * {@code sensitive4j-core} 而不触发任何 handler 类的加载时，注册表是空的，
         * 每次脱敏都会抛异常——而这只是"少了一次类加载"，不该是使用方的负担。
         *
         * <p>加载失败返回 {@code null}，调用方退回默认脱敏（用类型自带的 prefix/suffix）。
         *
         * @param type 类型
         * @return 处理器；没有对应实现时返回 {@code null}
         */
        public SensitiveHandler handlerOf(SensitiveType type) {
            SensitiveHandler handler = this.handlers.get(type);
            if (Objects.nonNull(handler))
                return handler;

            return load(type);
        }

        /**
         * 按命名约定加载处理器。
         *
         * @param type 类型
         * @return 处理器；加载失败返回 {@code null}
         */
        private SensitiveHandler load(SensitiveType type) {
            String className = SensitiveHandler.class.getPackageName()
                    + "." + type.name() + "SensitiveHandler";

            try {
                Class<?> clazz = Class.forName(className, true,
                        Thread.currentThread().getContextClassLoader());

                // 构造器会把自身注册进 handlers，这里的返回值只是让调用方少查一次
                return (SensitiveHandler) clazz.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | LinkageError e) {
                log.warn("[sensitive]-注册-{} 没有对应处理器，退回默认脱敏 message={}",
                        type, e.getMessage());
                return null;
            }
        }

        /**
         * 某类型是否已注册处理器。
         *
         * @param type 类型
         * @return 已注册返回 {@code true}
         */
        public boolean supports(SensitiveType type) {
            return this.handlers.containsKey(type);
        }
    }
}
