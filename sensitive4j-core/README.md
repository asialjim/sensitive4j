# sensitive4j-core

脱敏算法、加密策略、盲索引。**零框架依赖**——只有 SLF4J 和 commons-lang3。

## 脱敏

```java
SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "13812345678");
// 138****5678

SensitiveHandler.mask(SensitiveType.EMail, "zhangsan@example.com");
// zha*****@example.com    域名完整保留，否则认不出自己的邮箱

SensitiveHandler.mask(SensitiveType.ChineseName, "张三");
// 张*                    两字姓名只留首字，否则两个字全被遮等于没展示
```

8 个内置类型：`BankCard` / `ChineseCitizenIdCard` / `ChineseMobilePhone` / `ChineseTellPhone` / `ChineseName` / `EnglishName` / `EMail` / `Customer`。

每个类型把「合法性正则 + 保留前 N 位 + 保留后 N 位」绑在枚举上。**校验不通过时原样返回**——给错误数据打码只会掩盖问题。

自定义类型走 `Customer`，正则与位数在注解上给。

## 传输加密

```java
EncryptionContext context = new EncryptionContext(keyRepository, AlgorithmMode.MODERN);

// 带掩码的信封，用于接口响应
String envelope = context.encrypt("13812345678", SensitiveType.ChineseMobilePhone);
// _mask|MODERN|nonce|cipher|mac|138****5678

context.decrypt(envelope);              // 13812345678
EncryptionContext.maskOf(envelope);     // 138****5678
```

**解密按信封里的模式**，不按当前配置——从国密切到现代算法时，历史数据仍是 GM 加密的，它自己说明了用哪个模式。

| 模式 | 算法 | 额外依赖 |
|---|---|---|
| `MODERN` | ChaCha20-Poly1305 | 无，JDK 11+ 自带 |
| `GM` | SM4/CBC + HmacSM3 | `bcprov-jdk18on`（`optional`） |

GM 先验 MAC 再解密（Encrypt-then-MAC），比较用定长版本避免时序侧信道。

## 存储加密

```java
StoreCipher cipher = new StoreCipher(mode,
        new StoreEncryptor(keyRepository),
        new BlindIndexTokenizer(keyRepository, BlindIndexGranularity.BIGRAM, 8));

cipher.encrypt("110101199001011234");   // _st:xxx   确定性，支持等值查询
cipher.decrypt("_st:xxx");              // 110101199001011234

cipher.blindIndex("张三丰");             // " t1  t2 "  盲索引，支持模糊查询
cipher.queryTokens("三丰");              // [" t2 ", " t3 "]
```

**确定性加密**：IV = `HMAC-SHA256(sivKey, plaintext)[0..16]`。相同明文得相同密文，`WHERE id_card = ?` 才能匹配。

代价写在 `StoreEncryptor` 的 javadoc 里：泄露"两个值是否相等"。

**盲索引**：明文切成 n 元组，每段 HMAC 成定长 token。token 两侧必须带空格——不加的话 `LIKE '%abc%'` 会跨 token 边界误匹配。

## 密钥派生

一个主密钥用 HKDF 派生三把用途隔离的子密钥：

```text
valueKey = HKDF(encKey, "store:value:<mode>")     值加密
sivKey   = HKDF(macKey, "store:siv:<mode>")       合成 IV
indexKey = HKDF(macKey, "store:index:<mode>")     盲索引 HMAC
```

一处泄露不波及另外两处。轮换主密钥时一起换。

## 依赖

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-core</artifactId>
</dependency>
```
