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
package com.asialjim.sensitive4j.encrypt;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 加密往返与信封格式。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class EncryptionTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 造一把随机密钥。
     *
     * @param algorithm 算法名
     * @param bits      位数
     * @return 密钥
     * @throws GeneralSecurityException 算法不可用
     */
    private static SecretKey key(String algorithm, int bits) throws GeneralSecurityException {
        KeyGenerator generator = KeyGenerator.getInstance(algorithm);
        generator.init(bits, RANDOM);
        return generator.generateKey();
    }

    private static SecretKey chachaKey() throws GeneralSecurityException {
        return key("ChaCha20", 256);
    }

    @Test
    @DisplayName("MODERN：加解密往返")
    void modernRoundTrip() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();
        SecretKey encKey = chachaKey();

        EncryptionResult encrypted = strategy.encrypt("13812345678", encKey, null);

        assertEquals("13812345678", strategy.decrypt(encrypted, encKey, null));
    }

    @Test
    @DisplayName("MODERN：nonce 每次不同，密文每次不同")
    void modernNonceIsRandom() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();
        SecretKey encKey = chachaKey();

        EncryptionResult first = strategy.encrypt("same-plaintext", encKey, null);
        EncryptionResult second = strategy.encrypt("same-plaintext", encKey, null);

        assertNotEquals(first.toFormattedString(), second.toFormattedString());
    }

    @Test
    @DisplayName("MODERN：密文被改一个字节就解不开")
    void modernTamperDetected() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();
        SecretKey encKey = chachaKey();

        EncryptionResult encrypted = strategy.encrypt("secret", encKey, null);

        byte[] tampered = encrypted.encrypt().clone();
        tampered[0] ^= 0x01;

        EncryptionResult broken = new EncryptionResult(
                encrypted.algorithmMode(), encrypted.nonce(), tampered, encrypted.mac());

        assertThrows(GeneralSecurityException.class, () -> strategy.decrypt(broken, encKey, null));
    }

    @Test
    @DisplayName("MODERN：换密钥解不开")
    void modernWrongKey() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();

        EncryptionResult encrypted = strategy.encrypt("secret", chachaKey(), null);

        assertThrows(GeneralSecurityException.class,
                () -> strategy.decrypt(encrypted, chachaKey(), null));
    }

    @Test
    @DisplayName("MODERN：中文与换行都能往返")
    void modernUtf8() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();
        SecretKey encKey = chachaKey();
        String plaintext = "张三丰\n138****5678\n\t制表符";

        EncryptionResult encrypted = strategy.encrypt(plaintext, encKey, null);

        assertEquals(plaintext, strategy.decrypt(encrypted, encKey, null));
    }

    @Test
    @DisplayName("GM：加解密往返（BouncyCastle 不在时跳过）")
    void gmRoundTrip() throws GeneralSecurityException {
        Assumptions.assumeTrue(GmEncryptionStrategy.isAvailable(), "BouncyCastle 不可用");

        GmEncryptionStrategy strategy = new GmEncryptionStrategy();
        SecretKey encKey = key("SM4", 128);
        SecretKey macKey = key("HmacSM3", 256);

        EncryptionResult encrypted = strategy.encrypt("13812345678", encKey, macKey);

        assertEquals("13812345678", strategy.decrypt(encrypted, encKey, macKey));
    }

    @Test
    @DisplayName("GM：密文被篡改时 MAC 校验失败")
    void gmTamperDetected() throws GeneralSecurityException {
        Assumptions.assumeTrue(GmEncryptionStrategy.isAvailable(), "BouncyCastle 不可用");

        GmEncryptionStrategy strategy = new GmEncryptionStrategy();
        SecretKey encKey = key("SM4", 128);
        SecretKey macKey = key("HmacSM3", 256);

        EncryptionResult encrypted = strategy.encrypt("secret", encKey, macKey);

        byte[] tampered = encrypted.encrypt().clone();
        tampered[0] ^= 0x01;

        EncryptionResult broken = new EncryptionResult(
                encrypted.algorithmMode(), encrypted.nonce(), tampered, encrypted.mac());

        // 先验 MAC 再解密——密文被动过就直接拒绝，不喂给解密器
        GeneralSecurityException e = assertThrows(GeneralSecurityException.class,
                () -> strategy.decrypt(broken, encKey, macKey));
        assertTrue(e.getMessage().contains("MAC"));
    }

    @Test
    @DisplayName("GM：缺 macKey 直接拒绝")
    void gmRequiresMacKey() {
        Assumptions.assumeTrue(GmEncryptionStrategy.isAvailable(), "BouncyCastle 不可用");

        GmEncryptionStrategy strategy = new GmEncryptionStrategy();

        assertThrows(NullPointerException.class,
                () -> strategy.encrypt("x", key("SM4", 128), null));
    }

    @Test
    @DisplayName("信封：往返序列化")
    void envelopeRoundTrip() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();
        SecretKey encKey = chachaKey();

        String formatted = strategy.encrypt("13812345678", encKey, null).toFormattedString();

        assertTrue(EncryptionResult.isEncrypted(formatted));

        EncryptionResult parsed = EncryptionResult.fromFormattedString(formatted);
        assertEquals(AlgorithmMode.MODERN, parsed.algorithmMode());
        assertEquals("13812345678", strategy.decrypt(parsed, encKey, null));
    }

    @Test
    @DisplayName("信封：带掩码时掩码段能还原")
    void envelopeWithMask() {
        EncryptionResult result = new EncryptionResult(
                AlgorithmMode.MODERN, new byte[12], new byte[4], new byte[16], "138****5678");

        String formatted = result.toFormattedString();

        assertTrue(formatted.contains("138****5678"));
        assertEquals("138****5678", EncryptionResult.fromFormattedString(formatted).mask());
    }

    @Test
    @DisplayName("信封：没有掩码时段为空")
    void envelopeWithoutMask() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();

        String formatted = strategy.encrypt("x", chachaKey(), null).toFormattedString();

        // 六段，最后一段为空
        assertEquals(6, formatted.split("\\|", -1).length);
        assertTrue(formatted.endsWith("|"));
        assertEquals(null, EncryptionResult.fromFormattedString(formatted).mask());
    }

    @Test
    @DisplayName("信封：明文不被当成密文")
    void plaintextIsNotEnvelope() {
        assertFalse(EncryptionResult.isEncrypted("13812345678"));
        assertFalse(EncryptionResult.isEncrypted("_mask|incomplete"));
        assertFalse(EncryptionResult.isEncrypted(null));
        assertFalse(EncryptionResult.isEncrypted(""));
    }

    @Test
    @DisplayName("信封：格式错误时明确报错")
    void malformedEnvelope() {
        assertThrows(IllegalArgumentException.class,
                () -> EncryptionResult.fromFormattedString("not-an-envelope"));
        assertThrows(IllegalArgumentException.class,
                () -> EncryptionResult.fromFormattedString("_mask|UNKNOWN|a|b|c|d|"));
    }

    @Test
    @DisplayName("信封：toString 不泄露密文")
    void toStringDoesNotLeak() throws GeneralSecurityException {
        ModernEncryptionStrategy strategy = new ModernEncryptionStrategy();

        String text = strategy.encrypt("very-secret", chachaKey(), null).toString();

        assertFalse(text.contains("very-secret"));
        assertTrue(text.contains("MODERN"));
    }

    @Test
    @DisplayName("未知模式编码报错")
    void unknownMode() {
        assertThrows(IllegalArgumentException.class, () -> AlgorithmMode.fromCode("AES"));
        assertThrows(IllegalArgumentException.class, () -> AlgorithmMode.fromCode("gm"));
    }
}
