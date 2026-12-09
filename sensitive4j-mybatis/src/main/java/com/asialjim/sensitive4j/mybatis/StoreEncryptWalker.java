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
package com.asialjim.sensitive4j.mybatis;

import com.asialjim.sensitive4j.encrypt.store.StoreCipher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

/**
 * 递归处理对象图上带 {@link StoreEncrypt} 的字段。
 *
 * <h2>为什么递归</h2>
 *
 * <p>MyBatis 传进来的参数很少是裸的实体：
 *
 * <ul>
 *   <li>{@code update(entity)} → 单个实体</li>
 *   <li>{@code update(@Param("id") Long id, @Param("e") Entity e)} → {@code Map}</li>
 *   <li>{@code insertBatch(List<Entity>)} → 集合</li>
 * </ul>
 *
 * <p>这几种都要能处理，所以入口先展开集合与 Map，再对每个对象递归扫字段。
 *
 * <h2>为什么用 IdentityHashMap 去重</h2>
 *
 * <p>同一个对象可能在参数图里出现多次（比如既在 {@code List} 里又被单独引用）。
 * 不去重会加密两次——第二次加密的是密文，虽然 {@code StoreEncryptor} 有幂等保护，
 * 但盲索引会被重复写，而且白跑一趟。
 *
 * <p>更重要的是防循环引用：{@code a.parent = b; b.child = a} 这种结构不去重就是
 * 无限递归。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
final class StoreEncryptWalker {

    private static final Logger log = LoggerFactory.getLogger(StoreEncryptWalker.class);

    /**
     * 递归深度上限。
     *
     * <p>实体图不该有多深。设上限是为了在真的出现异常结构时快速失败，
     * 而不是等到 {@code StackOverflowError}。
     */
    private static final int MAX_DEPTH = 16;

    /**
     * 不处理的包前缀。
     *
     * <p>JDK 与常见框架的类不会带我们的注解，扫它们纯属浪费——
     * 一个 {@code String} 要反射全部字段。
     */
    private static final List<String> SKIP_PACKAGES = List.of(
            "java.", "javax.", "jakarta.", "sun.", "com.sun.",
            "org.springframework.", "org.apache.ibatis.", "org.mybatis.");

    private StoreEncryptWalker() {
    }

    /**
     * 加密一个参数对象图。
     *
     * @param root  根对象
     * @param cipher 加密门面
     */
    static void encrypt(Object root, StoreCipher cipher) {
        walk(root, cipher, true, new IdentityHashMap<>(), 0);
    }

    /**
     * 解密一个参数对象图。
     *
     * @param root   根对象
     * @param cipher 加密门面
     */
    static void decrypt(Object root, StoreCipher cipher) {
        walk(root, cipher, false, new IdentityHashMap<>(), 0);
    }

    /**
     * 递归遍历。
     *
     * @param node   当前节点
     * @param cipher 加密门面
     * @param encrypt {@code true} 加密，{@code false} 解密
     * @param seen   已处理的对象
     * @param depth  当前深度
     */
    private static void walk(Object node, StoreCipher cipher, boolean encrypt,
                             IdentityHashMap<Object, Boolean> seen, int depth) {

        if (Objects.isNull(node) || depth > MAX_DEPTH)
            return;

        // 集合与数组先展开
        if (node instanceof Collection<?> collection) {
            for (Object element : collection)
                walk(element, cipher, encrypt, seen, depth + 1);
            return;
        }

        if (node.getClass().isArray()) {
            int length = Array.getLength(node);
            for (int i = 0; i < length; i++)
                walk(Array.get(node, i), cipher, encrypt, seen, depth + 1);
            return;
        }

        if (node instanceof Map<?, ?> map) {
            // 只处理 value：MyBatis 的 @Param 包装 Map 里 key 是参数名
            for (Object value : map.values())
                walk(value, cipher, encrypt, seen, depth + 1);
            return;
        }

        if (isSkipped(node.getClass()))
            return;

        if (seen.put(node, Boolean.TRUE) != null)
            return;

        for (Field field : fieldsOf(node.getClass())) {
            StoreEncrypt annotation = field.getAnnotation(StoreEncrypt.class);

            if (Objects.nonNull(annotation))
                handleField(node, field, annotation, cipher, encrypt);

            // 嵌套对象继续递归（不论该字段有没有注解）
            walk(readQuietly(node, field), cipher, encrypt, seen, depth + 1);
        }
    }

    /**
     * 处理单个带注解的字段。
     *
     * @param owner      字段所属对象
     * @param field      字段
     * @param annotation 注解
     * @param cipher     加密门面
     * @param encrypt    {@code true} 加密
     */
    private static void handleField(Object owner, Field field,
                                    StoreEncrypt annotation, StoreCipher cipher, boolean encrypt) {

        Object raw = readQuietly(owner, field);

        if (!(raw instanceof String value) || value.isEmpty())
            return;

        String processed = encrypt ? cipher.encrypt(value) : cipher.decrypt(value);

        if (!Objects.equals(processed, value))
            writeQuietly(owner, field, processed);

        if (encrypt && annotation.searchable())
            writeBlindIndex(owner, field, annotation, cipher, value);
    }

    /**
     * 写盲索引。
     *
     * @param owner      所属对象
     * @param field      原字段
     * @param annotation 注解
     * @param cipher     加密门面
     * @param plaintext  明文
     */
    private static void writeBlindIndex(Object owner, Field field, StoreEncrypt annotation,
                                        StoreCipher cipher, String plaintext) {

        String indexFieldName = annotation.blindIndexField().isEmpty()
                ? field.getName() + "Idx"
                : annotation.blindIndexField();

        Field indexField = findField(owner.getClass(), indexFieldName);

        if (Objects.isNull(indexField)) {
            log.warn("[sensitive]-存储-{} 标了 searchable 但没有对应字段 {}，盲索引未生成",
                    field.getName(), indexFieldName);
            return;
        }

        writeQuietly(owner, indexField, cipher.blindIndex(plaintext));
    }

    /**
     * 读字段值。
     *
     * @param owner 对象
     * @param field 字段
     * @return 值；读不到返回 {@code null}
     */
    private static Object readQuietly(Object owner, Field field) {
        try {
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * 写字段值。
     *
     * <p>{@code final} 字段跳过——MyBatis 的实体极少用 final，但真遇到时
     * 抛异常会让整条 SQL 失败，不如跳过并记日志。
     *
     * @param owner 对象
     * @param field 字段
     * @param value 值
     */
    private static void writeQuietly(Object owner, Field field, String value) {
        if (Modifier.isFinal(field.getModifiers())) {
            log.warn("[sensitive]-存储-{} 是 final 字段，无法写入", field.getName());
            return;
        }

        try {
            field.setAccessible(true);
            field.set(owner, value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.warn("[sensitive]-存储-写字段 {} 失败: {}", field.getName(), e.getMessage());
        }
    }

    /**
     * 取一个类（含父类）的全部实例字段。
     *
     * @param type 类型
     * @return 字段列表
     */
    private static List<Field> fieldsOf(Class<?> type) {
        List<Field> fields = new ArrayList<>();

        for (Class<?> current = type; Objects.nonNull(current) && current != Object.class;
             current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()))
                    continue;
                fields.add(field);
            }
        }

        return fields;
    }

    /**
     * 按名字找字段。
     *
     * @param type 类型
     * @param name 字段名
     * @return 字段；不存在返回 {@code null}
     */
    private static Field findField(Class<?> type, String name) {
        for (Class<?> current = type; Objects.nonNull(current) && current != Object.class;
             current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // 继续往父类找
            }
        }

        return null;
    }

    /**
     * 是否跳过某个类。
     *
     * @param type 类型
     * @return 跳过返回 {@code true}
     */
    private static boolean isSkipped(Class<?> type) {
        String name = type.getName();

        for (String prefix : SKIP_PACKAGES) {
            if (name.startsWith(prefix))
                return true;
        }

        return false;
    }
}
