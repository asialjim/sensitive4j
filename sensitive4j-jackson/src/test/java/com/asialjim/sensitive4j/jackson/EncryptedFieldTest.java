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
package com.asialjim.sensitive4j.jackson;

import com.asialjim.sensitive4j.annotation.Sensitive;
import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.KeyGenerator;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 加密字段的展示与回传。
 *
 * <h2>要解决的问题</h2>
 *
 * <p>加密字段在三个位置有三种形态：
 *
 * <table border="1">
 *   <caption>同一字段的三种形态</caption>
 *   <tr><th>位置</th><th>形态</th><th>谁负责</th></tr>
 *   <tr><td>数据库</td><td>{@code _mask|MODERN|...} 密文信封</td><td>加密层</td></tr>
 *   <tr><td>接口响应</td><td>{@code 138****5678} 掩码</td><td>Jackson 序列化</td></tr>
 *   <tr><td>接口请求（回传）</td><td>掩码 → {@code null}</td><td>Jackson 反序列化</td></tr>
 * </table>
 *
 * <p>关键在于<b>掩码是在加密时就算好并写进信封的</b>，所以序列化时不需要密钥、
 * 不需要解密——直接从第六段取出来即可。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class EncryptedFieldTest {

    /**
     * 带加密字段的 DTO。
     */
    public static class UserDto {

        /**
         * 手机号：数据库里是密文，接口上是掩码。
         */
        @Sensitive(SensitiveType.ChineseMobilePhone)
        public String mobile;

        /**
         * 普通字段。
         */
        public String nickname;
    }

    private EncryptionContext context;

    private JsonMapper mapper;

    @BeforeEach
    void setUp() throws GeneralSecurityException {
        SecretKeyRepository repository = mode -> {
            byte[] seed = new byte[32];
            SecureRandom random = SecureRandom.getInstance("SHA1PRNG");
            random.setSeed(seed);

            KeyGenerator generator = KeyGenerator.getInstance("ChaCha20");
            generator.init(256, random);

            return new SecretKeyRepository.KeyTriple(generator.generateKey(), null);
        };

        this.context = new EncryptionContext(repository, AlgorithmMode.MODERN);

        // 有加密门面：@Sensitive 生成完整 _mask 信封
        this.mapper = JsonMapper.builder()
                .addModule(new SensitiveModule(this.context))
                .build();
    }

    @Test
    @DisplayName("加密时把掩码写进信封")
    void envelopeCarriesMask() throws GeneralSecurityException {
        String envelope = this.context.encrypt("13812345678", SensitiveType.ChineseMobilePhone);

        assertTrue(envelope.startsWith("_mask|"), envelope);
        assertEquals("138****5678", EncryptionContext.maskOf(envelope));
    }

    @Test
    @DisplayName("序列化：明文字段变成完整 _mask 信封，掩码在第六段")
    void serializeProducesEnvelope() {
        UserDto dto = new UserDto();
        dto.mobile = "13812345678";
        dto.nickname = "alice";

        String json = this.mapper.writeValueAsString(dto);

        // 接口响应里是信封，不是纯掩码——前端要能原样回传
        assertTrue(json.contains("_mask|"), json);
        assertTrue(json.contains("138****5678"), json);
        // 明文绝不出现
        assertFalse(json.contains("13812345678"), json);
    }

    @Test
    @DisplayName("反序列化：回传的纯掩码置 null（前端没回传信封时）")
    void deserializeMaskedToNull() {
        UserDto dto = this.mapper.readValue(
                "{\"mobile\":\"138****5678\"}", UserDto.class);

        assertNull(dto.mobile);
    }

    @Test
    @DisplayName("反序列化：回传的 _mask 信封被解密成明文")
    void deserializeEnvelopeDecrypts() throws GeneralSecurityException {
        UserDto dto = this.mapper.readValue(
                "{\"mobile\":\"138****5678\"}", UserDto.class);
        assertNull(dto.mobile);

        // 前端原样回传整个信封
        String envelope = this.context.encrypt("13812345678", SensitiveType.ChineseMobilePhone);
        UserDto fromEnvelope = this.mapper.readValue(
                "{\"mobile\":\"" + envelope + "\"}", UserDto.class);

        // 解出来的就是明文，可以直接写库
        assertEquals("13812345678", fromEnvelope.mobile);
    }

    @Test
    @DisplayName("完整往返：库→明文→信封→前端→回传→明文")
    void fullRoundTrip() throws GeneralSecurityException {
        // 1. 从库里读出来的明文（Interceptor 已经把 _st: 解开了）
        UserDto stored = new UserDto();
        stored.mobile = "13812345678";

        // 2. 序列化：接口响应是 _mask 信封
        String toFrontend = this.mapper.writeValueAsString(stored);
        assertTrue(toFrontend.contains("_mask|"), toFrontend);

        // 3. 前端 mask() 取第六段展示
        String jsonValue = toFrontend.replaceAll(".*\"mobile\":\"([^\"]*)\".*", "$1");
        assertEquals("138****5678", EncryptionContext.maskOf(jsonValue));

        // 4. 前端原样回传整个信封
        UserDto fromFrontend = this.mapper.readValue(toFrontend, UserDto.class);

        // 5. 反序列化得到明文，可以直接进 StoreEncryptInterceptor 加密写库
        assertEquals("13812345678", fromFrontend.mobile);
    }

    @Test
    @DisplayName("没有加密门面时降级为单向打码")
    void degradesWithoutEncryption() {
        JsonMapper plainMapper = JsonMapper.builder()
                .addModule(new SensitiveModule())
                .build();

        UserDto dto = new UserDto();
        dto.mobile = "13812345678";

        String json = plainMapper.writeValueAsString(dto);

        // 没有密钥就生成不了信封，只能打码
        assertEquals("{\"mobile\":\"138****5678\",\"nickname\":null}", json);
    }

    @Test
    @DisplayName("回传真实值仍然可以写入")
    void realValueStillAccepted() {
        UserDto dto = this.mapper.readValue("{\"mobile\":\"13900001111\"}", UserDto.class);

        assertEquals("13900001111", dto.mobile);
    }
}
