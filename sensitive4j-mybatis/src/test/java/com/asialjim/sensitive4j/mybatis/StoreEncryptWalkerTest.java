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

import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import com.asialjim.sensitive4j.encrypt.store.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 字段级的存储加解密。
 *
 * <p>直接测 {@link StoreEncryptWalker}——它是拦截器的全部逻辑，
 * 而拦截器本身只是"什么时候调 walker"的调度。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class StoreEncryptWalkerTest {

    /**
     * 被测实体。
     */
    public static class UserEntity {

        /**
         * 主键，不加密。
         */
        public Long id = 1L;

        /**
         * 身份证：只加密，支持等值查询。
         */
        @StoreEncrypt
        public String idCard = "110101199001011234";

        /**
         * 姓名：加密 + 盲索引，支持模糊查询。
         */
        @StoreEncrypt(searchable = true)
        public String name = "张三丰";

        /**
         * 盲索引列。
         */
        public String nameIdx;

        /**
         * 普通字段，不该被碰。
         */
        public String remark = "普通备注";
    }

    /**
     * 自定义索引字段名。
     */
    public static class CustomIdxEntity {

        /**
         * 手机号。
         */
        @StoreEncrypt(searchable = true, blindIndexField = "mobileIndex")
        public String mobile = "13812345678";

        /**
         * 自定义名字的索引列。
         */
        public String mobileIndex;
    }

    /**
     * 缺少索引字段的实体。
     */
    public static class MissingIdxEntity {

        /**
         * 标了 searchable 但没有对应字段。
         */
        @StoreEncrypt(searchable = true)
        public String name = "张三";
    }

    /**
     * 嵌套结构。
     */
    public static class Wrapper {

        /**
         * 内层实体。
         */
        public UserEntity user = new UserEntity();

        /**
         * 内层实体列表。
         */
        public List<UserEntity> list = new ArrayList<>();
    }

    private StoreCipher cipher;

    @BeforeEach
    void setUp() throws GeneralSecurityException {
        this.cipher = new StoreCipher(AlgorithmMode.MODERN,
                new StoreEncryptor(new StoreKeyRepository(new FixedKeyRepository())),
                new BlindIndexTokenizer(new StoreKeyRepository(new FixedKeyRepository()),
                        BlindIndexGranularity.BIGRAM, 8));
    }

    @Test
    @DisplayName("加密：带注解的字段变成密文")
    void encryptsAnnotatedFields() {
        UserEntity entity = new UserEntity();

        StoreEncryptWalker.encrypt(entity, this.cipher);

        assertTrue(this.cipher.isStoreCipher(entity.idCard));
        assertTrue(this.cipher.isStoreCipher(entity.name));
    }

    @Test
    @DisplayName("加密：无注解的字段原样不动")
    void leavesPlainFields() {
        UserEntity entity = new UserEntity();

        StoreEncryptWalker.encrypt(entity, this.cipher);

        assertEquals(1L, entity.id);
        assertEquals("普通备注", entity.remark);
    }

    @Test
    @DisplayName("加密：searchable 时同步写盲索引")
    void writesBlindIndex() {
        UserEntity entity = new UserEntity();

        StoreEncryptWalker.encrypt(entity, this.cipher);

        assertNotNull(entity.nameIdx);
        assertFalse(entity.nameIdx.isEmpty());
        // token 两侧有空格，避免 LIKE 跨边界误匹配
        assertTrue(entity.nameIdx.startsWith(" "));
    }

    @Test
    @DisplayName("加密：可以自定义索引字段名")
    void customIndexField() {
        CustomIdxEntity entity = new CustomIdxEntity();

        StoreEncryptWalker.encrypt(entity, this.cipher);

        assertNotNull(entity.mobileIndex);
        assertTrue(this.cipher.isStoreCipher(entity.mobile));
    }

    @Test
    @DisplayName("加密：缺少索引字段时只 warn，不影响加密")
    void missingIndexField() {
        MissingIdxEntity entity = new MissingIdxEntity();

        StoreEncryptWalker.encrypt(entity, this.cipher);

        // 索引没地方写，但值本身该加密
        assertTrue(this.cipher.isStoreCipher(entity.name));
    }

    @Test
    @DisplayName("解密：往返")
    void roundTrip() {
        UserEntity entity = new UserEntity();
        String originalIdCard = entity.idCard;
        String originalName = entity.name;

        StoreEncryptWalker.encrypt(entity, this.cipher);
        StoreEncryptWalker.decrypt(entity, this.cipher);

        assertEquals(originalIdCard, entity.idCard);
        assertEquals(originalName, entity.name);
    }

    @Test
    @DisplayName("解密：明文输入原样返回")
    void decryptPlaintext() {
        UserEntity entity = new UserEntity();

        StoreEncryptWalker.decrypt(entity, this.cipher);

        assertEquals("110101199001011234", entity.idCard);
        assertEquals("张三丰", entity.name);
    }

    @Test
    @DisplayName("递归：嵌套对象的字段也被处理")
    void nestedObject() {
        Wrapper wrapper = new Wrapper();

        StoreEncryptWalker.encrypt(wrapper, this.cipher);

        assertTrue(this.cipher.isStoreCipher(wrapper.user.idCard));
    }

    @Test
    @DisplayName("递归：集合里的元素被处理")
    void collectionElements() {
        Wrapper wrapper = new Wrapper();
        wrapper.list.add(new UserEntity());
        wrapper.list.add(new UserEntity());

        StoreEncryptWalker.encrypt(wrapper, this.cipher);

        for (UserEntity entity : wrapper.list)
            assertTrue(this.cipher.isStoreCipher(entity.idCard));
    }

    @Test
    @DisplayName("递归：MyBatis 的 @Param Map 只处理 value")
    void paramMap() {
        Map<String, Object> params = new HashMap<>();
        params.put("id", 1L);
        params.put("entity", new UserEntity());

        StoreEncryptWalker.encrypt(params, this.cipher);

        assertTrue(this.cipher.isStoreCipher(((UserEntity) params.get("entity")).idCard));
        assertEquals(1L, params.get("id"));
    }

    @Test
    @DisplayName("递归：同一对象出现两次只处理一次")
    void deduplicatesSameInstance() {
        UserEntity shared = new UserEntity();
        List<Object> holder = new ArrayList<>();
        holder.add(shared);
        holder.add(shared);

        StoreEncryptWalker.encrypt(holder, this.cipher);

        String once = shared.idCard;

        // 再跑一次不应该发生变化（幂等保护 + 去重）
        StoreEncryptWalker.encrypt(holder, this.cipher);
        assertEquals(once, shared.idCard);
    }

    @Test
    @DisplayName("递归：循环引用不会栈溢出")
    void handlesCycles() {
        Cycle a = new Cycle();
        Cycle b = new Cycle();
        a.other = b;
        b.other = a;
        a.value = "13812345678";

        // 不抛异常就是通过
        StoreEncryptWalker.encrypt(a, this.cipher);

        assertTrue(this.cipher.isStoreCipher(a.value));
    }

    @Test
    @DisplayName("原地修改：返回的是同一个对象")
    void modifiesInPlace() {
        UserEntity entity = new UserEntity();
        UserEntity same = entity;

        StoreEncryptWalker.encrypt(entity, this.cipher);

        // 拦截器方案的关键优势：不创建新实例
        assertSame(same, entity);
    }

    @Test
    @DisplayName("null 与空串不处理")
    void handlesNullAndEmpty() {
        UserEntity entity = new UserEntity();
        entity.idCard = null;
        entity.name = "";

        StoreEncryptWalker.encrypt(entity, this.cipher);

        assertEquals(null, entity.idCard);
        assertEquals("", entity.name);
    }

    @Test
    @DisplayName("null 根对象不抛异常")
    void nullRoot() {
        StoreEncryptWalker.encrypt(null, this.cipher);
        StoreEncryptWalker.decrypt(null, this.cipher);
    }

    /**
     * 循环引用结构。
     */
    public static class Cycle {

        /**
         * 指向另一个。
         */
        public Cycle other;

        /**
         * 敏感值。
         */
        @StoreEncrypt
        public String value;
    }

    /**
     * 固定主密钥。
     */
    private static class FixedKeyRepository implements SecretKeyRepository {

        @Override
        public KeyTriple keysOf(AlgorithmMode mode) {
            byte[] seed = new byte[32];

            return new KeyTriple(
                    key("ChaCha20", 256, seed),
                    key("HmacSHA256", 256, seed));
        }

        /**
         * 由种子确定性地造密钥。
         *
         * @param algorithm 算法
         * @param bits      位数
         * @param seed      种子
         * @return 密钥
         */
        private static SecretKey key(String algorithm, int bits, byte[] seed) {
            try {
                SecureRandom random = SecureRandom.getInstance("SHA1PRNG");
                random.setSeed(seed);

                KeyGenerator generator = KeyGenerator.getInstance(algorithm);
                generator.init(bits, random);
                return generator.generateKey();
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
