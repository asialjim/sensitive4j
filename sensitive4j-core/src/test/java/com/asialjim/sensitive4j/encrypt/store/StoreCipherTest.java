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
package com.asialjim.sensitive4j.encrypt.store;

import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 存储加密与盲索引。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class StoreCipherTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    private StoreKeyRepository keyRepository;

    private StoreEncryptor encryptor;

    private StoreCipher cipher;

    @BeforeEach
    void setUp() throws GeneralSecurityException {
        this.keyRepository = new StoreKeyRepository(new FixedKeyRepository());
        this.encryptor = new StoreEncryptor(this.keyRepository);
        this.cipher = new StoreCipher(AlgorithmMode.MODERN, this.encryptor,
                new BlindIndexTokenizer(this.keyRepository, BlindIndexGranularity.BIGRAM, 8));
    }

    @Test
    @DisplayName("存储密文：往返")
    void roundTrip() {
        String cipherText = this.encryptor.encrypt(AlgorithmMode.MODERN, "13812345678");

        assertTrue(StoreEncryptor.isStoreCipher(cipherText));
        assertEquals("13812345678", this.encryptor.decrypt(cipherText));
    }

    @Test
    @DisplayName("存储密文：相同明文得相同密文，等值查询才可能")
    void deterministic() {
        String first = this.encryptor.encrypt(AlgorithmMode.MODERN, "110101199001011234");
        String second = this.encryptor.encrypt(AlgorithmMode.MODERN, "110101199001011234");

        // 随机 IV 会让同一明文每次密文不同，SQL 的 = 查询永远匹配不上
        assertEquals(first, second);
    }

    @Test
    @DisplayName("存储密文：不同明文得不同密文")
    void differentPlaintext() {
        assertNotEquals(
                this.encryptor.encrypt(AlgorithmMode.MODERN, "a"),
                this.encryptor.encrypt(AlgorithmMode.MODERN, "b"));
    }

    @Test
    @DisplayName("存储密文：已是密文时不再加密")
    void idempotent() {
        String once = this.encryptor.encrypt(AlgorithmMode.MODERN, "secret");
        String twice = this.encryptor.encrypt(AlgorithmMode.MODERN, once);

        // 重复加密会变成"密文的密文"，解密一次拿到的是密文
        assertEquals(once, twice);
    }

    @Test
    @DisplayName("存储密文：null 与空串原样返回")
    void handlesEmpty() {
        assertEquals(null, this.encryptor.encrypt(AlgorithmMode.MODERN, null));
        assertEquals("", this.encryptor.encrypt(AlgorithmMode.MODERN, ""));
        assertEquals(null, this.encryptor.decrypt(null));
        assertEquals("", this.encryptor.decrypt(""));
    }

    @Test
    @DisplayName("存储密文：非密文的输入解密时原样返回")
    void decryptPlaintext() {
        assertEquals("plain", this.encryptor.decrypt("plain"));
    }

    @Test
    @DisplayName("存储密文：前缀与传输层区分")
    void prefixDiffersFromTransfer() {
        String stored = this.encryptor.encrypt(AlgorithmMode.MODERN, "x");

        assertTrue(stored.startsWith("_st:"));
        assertFalse(stored.startsWith("_mask"));
        // 传输层的判断不该把它当密文
        assertEquals("_st:", StoreEncryptor.PREFIX);
    }

    @Test
    @DisplayName("存储密文：换主密钥得到乱码，不会抛异常")
    void wrongKeyGivesGarbage() {
        String cipherText = this.encryptor.encrypt(AlgorithmMode.MODERN, "secret");

        StoreEncryptor other = new StoreEncryptor(
                new StoreKeyRepository(new FixedKeyRepository(true)));

        // 确定性加密没有完整性保护——ChaCha20 单靠密钥流，密钥错了只是解出乱码。
        // 这是为了等值查询刻意放弃的：加了 MAC 就会多一段，且必须每条记录单独校验，
        // 数据库层面看不出"这条被篡改过"。完整性靠数据库的访问控制来保证
        String decrypted = other.decrypt(cipherText);

        assertNotEquals("secret", decrypted);
    }

    @Test
    @DisplayName("存储密文：中文与换行往返")
    void utf8() {
        String plaintext = "张三丰\n110101********1234";

        assertEquals(plaintext,
                this.encryptor.decrypt(this.encryptor.encrypt(AlgorithmMode.MODERN, plaintext)));
    }

    @Test
    @DisplayName("盲索引：相同明文得相同索引")
    void indexIsDeterministic() {
        assertEquals(this.cipher.blindIndex("张三丰"), this.cipher.blindIndex("张三丰"));
    }

    @Test
    @DisplayName("盲索引：大小写与首尾空白归一化")
    void indexNormalized() {
        assertEquals(this.cipher.blindIndex("John"), this.cipher.blindIndex("  JOHN  "));
    }

    @Test
    @DisplayName("盲索引：不同明文得不同索引")
    void indexDiffers() {
        assertNotEquals(this.cipher.blindIndex("张三丰"), this.cipher.blindIndex("李四"));
    }

    @Test
    @DisplayName("盲索引：token 两侧有空格，避免跨边界误匹配")
    void indexHasSurroundingSpaces() {
        String index = this.cipher.blindIndex("张三丰");

        assertTrue(index.startsWith(" "));
        assertTrue(index.endsWith(" "));
    }

    @Test
    @DisplayName("盲索引：BIGRAM 切出 n-1 个 token")
    void bigramTokens() {
        // "张三丰" 三字，二元组是 "张三" 与 "三丰"，共 2 个
        String index = this.cipher.blindIndex("张三丰");
        long count = index.trim().split("\\s+").length;

        assertEquals(2, count);
    }

    @Test
    @DisplayName("盲索引：查询 token 能被索引内容包含")
    void queryTokensMatchIndex() {
        String index = this.cipher.blindIndex("张三丰");
        List<String> tokens = this.cipher.queryTokens("三丰");

        // LIKE '% token %' 的语义
        assertFalse(tokens.isEmpty());
        for (String token : tokens)
            assertTrue(index.contains(token), token + " 不在索引里");
    }

    @Test
    @DisplayName("盲索引：关键词短于粒度时返回空列表")
    void queryTooShort() {
        assertTrue(this.cipher.queryTokens("张").isEmpty());
    }

    @Test
    @DisplayName("盲索引：空输入返回空串")
    void indexEmpty() {
        assertEquals("", this.cipher.blindIndex(""));
        assertEquals("", this.cipher.blindIndex(null));
    }

    @Test
    @DisplayName("盲索引：token 长度受配置约束")
    void tokenLength() {
        String index = this.cipher.blindIndex("张三丰");

        for (String token : index.trim().split("\\s+"))
            assertEquals(8, token.length());
    }

    @Test
    @DisplayName("盲索引：UNIGRAM 粒度支持单字查询")
    void unigram() {
        StoreCipher unigramCipher = new StoreCipher(AlgorithmMode.MODERN, this.encryptor,
                new BlindIndexTokenizer(this.keyRepository, BlindIndexGranularity.UNIGRAM, 8));

        assertFalse(unigramCipher.queryTokens("张").isEmpty());
    }

    @Test
    @DisplayName("子密钥：三把互不相同")
    void derivedKeysDiffer() {
        StoreKeyRepository.StoreKeys keys = this.keyRepository.keysOf(AlgorithmMode.MODERN);

        assertNotEquals(
                java.util.Arrays.toString(keys.valueKey().getEncoded()),
                java.util.Arrays.toString(keys.sivKey()));
        assertNotEquals(
                java.util.Arrays.toString(keys.sivKey()),
                java.util.Arrays.toString(keys.indexKey()));
    }

    @Test
    @DisplayName("子密钥：同一模式多次取到同一个对象")
    void keysCached() {
        assertTrue(this.keyRepository.keysOf(AlgorithmMode.MODERN)
                == this.keyRepository.keysOf(AlgorithmMode.MODERN));
    }

    /**
     * 固定主密钥的仓储。
     *
     * <p>用固定种子而不是随机密钥：测试要验证"相同明文得相同密文"，
     * 每次运行換密钥会让跨用例的比较失去意义。
     */
    private static class FixedKeyRepository implements SecretKeyRepository {

        private final boolean different;

        private FixedKeyRepository() {
            this(false);
        }

        private FixedKeyRepository(boolean different) {
            this.different = different;
        }

        @Override
        public KeyTriple keysOf(AlgorithmMode mode) {
            byte[] seed = new byte[32];
            new SecureRandom(new byte[]{(byte) (this.different ? 2 : 1)}).nextBytes(seed);

            return new KeyTriple(
                    key("ChaCha20", 256, seed),
                    key("HmacSHA256", 256, seed));
        }

        /**
         * 由种子确定性地造一把密钥。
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
