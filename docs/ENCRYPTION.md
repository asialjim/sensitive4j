# 加密（`encrypt`）

`com.asialjim.sensitive4j.encrypt` 负责把明文变成 `_mask|` 信封，以及反向还原。

---

## 两种加密，两个前缀

| | `_mask\|` 信封 | `_st:` 存储密文 |
|---|---|---|
| 出现在 | 接口响应、日志 | 数据库 |
| 含掩码 | 是（第六段） | 否 |
| 段数 | 6 | 1 段（前缀 + Base64） |
| 可否被前端理解 | 是（切分第六段） | 否（前端不该看到） |
| 能否等值查询 | 不能（非确定性） | 能（确定性 + 盲索引） |

**绝不混用**：数据库不能存 `_mask`（泄露掩码段），接口不能返回 `_st:`（说明存储密文漏出来了）。

---

## `_mask|` 信封结构

```text
_mask | MODERN | nonce | cipher | mac | mask
  ①       ②       ③       ④      ⑤     ⑥
```

| 段 | 内容 | 编码 |
|---|---|---|
| ① | `_mask` 字面量 | — |
| ② | `AlgorithmMode` 的码值 | — |
| ③ | IV / nonce，**固定 16 字节** | Base64 URL-safe |
| ④ | 密文 | Base64 URL-safe |
| ⑤ | MAC | Base64 URL-safe |
| ⑥ | 掩码展示值 | — |

### 为什么要固定 16 字节 IV

不同算法的 IV 需求不同：

- SM4-CBC 需要 16 字节
- ChaCha20 需要 12 字节

固定 16 字节让信封结构统一，MODERN 模式只用前 12 字节。

**替代方案被否**：按算法存不同长度的 IV。否掉因为信封解析要读算法字段才知道 IV 多长——先读②再解析③，解析逻辑变得依赖前一段，容易出错。

### 为什么末尾不加分隔符

```java
// 正确
"_mask|MODERN|nonce|cipher|mac|138****5678"

// 错误（多一个 |）
"_mask|MODERN|nonce|cipher|mac|138****5678|"
```

`"a|b".split("\\|", -1)` 得到 2 段，`"a|b|".split("\\|", -1)` 得到 3 段——**末尾的分隔符会被当成空段**。

如果信封末尾带 `|`，`SEGMENTS == 6` 的判断永远为假，`isEncrypted()` 永远返回 `false`。

这个 bug 在参考实现里存在，`sensitive4j` 修正了它。

---

## `AlgorithmMode`

```java
public enum AlgorithmMode implements Code {
    GM    ("GM",     "国密算法(SM4-SM3)",          "SM4",      "HmacSM3"),
    MODERN("MODERN", "现代算法(ChaCha20-Poly1305)", "ChaCha20", "ChaCha20"),
}
```

| 模式 | 对称加密 | MAC 算法 | 依赖 |
|---|---|---|---|
| `MODERN` | ChaCha20 | HMAC-SHA256 | **JDK 自带** |
| `GM` | SM4-CBC | HmacSM3 | **BouncyCastle**（optional） |

### MODERN

JDK 17+ 自带 ChaCha20（`Cipher.getInstance("ChaCha20")`），不需要额外依赖。

**注意**：JDK 的 `ChaCha20` 是流密码模式，**不接受 `IvParameterSpec`**，必须用：

```java
new ChaCha20ParameterSpec(iv, 1);      // initialCounter = 1
```

其中 `iv` 是 12 字节（不是 16）。信封里存 16 字节，MODERN 只用前 12。

MAC 部分单独用 HMAC-SHA256，而不是依赖 ChaCha20-Poly1305 的 AEAD——因为 Java 的 `ChaCha20` 实现不含 Poly1305，要 AEAD 得用 `ChaCha20-Poly1305` 算法名，但那样 IV 处理又不一样。分开做 MAC 更可控。

### GM

国密 SM4-CBC + HmacSM3。

**需要 BouncyCastle**：

```xml
<dependency>
    <groupId>org.bouncycastle</groupId>
    <artifactId>bcprov-jdk18on</artifactId>
</dependency>
```

`sensitive4j-core` 把 BouncyCastle 声明为 `optional`。**没有它时选 `GM` 会在启动期抛异常**，不降级到 MODERN——静默的安全降级比启动失败更危险。

---

## 确定性加密（SIV）

### 问题

普通加密每次用随机 IV：

```text
encrypt("13812345678")  →  _mask|MODERN|AAA...|XXX...|...
encrypt("13812345678")  →  _mask|MODERN|BBB...|YYY...|...
```

相同明文得到不同密文。这带来两个后果：

- 好：密文不可关联，攻击者无法判断两条记录是否是同一个人
- 坏：**无法用密文做等值查询**（`WHERE mobile = ?` 要用明文加密后比对）

### 方案：合成 IV

```
iv = HMAC-SHA256(sivKey, plaintext)[0..16]
```

IV 由**明文本身**确定性派生：

```text
encrypt("13812345678")  →  _mask|MODERN|SAME_IV|SAME_CIPHER|...
encrypt("13812345678")  →  _mask|MODERN|SAME_IV|SAME_CIPHER|...
```

相同明文 → 相同密文 → 可以等值查询。

### 代价

**泄露"两个值是否相等"**。攻击者拿到密文库后，能判断哪些用户手机号相同。

对**高基数字段**（手机号、身份证号、银行卡号），这个代价可以接受——重复值很少。

对**低基数字段**（性别、城市、年龄），重复值很多，不该用确定性加密。

### 为什么 `sivKey` 单独派生

如果 IV 直接用 `valueKey` 派生，那么知道 `valueKey` 的人能反推 IV 规律。用独立的 `sivKey` 做用途隔离。

---

## 密钥派生

```text
主密钥 enc-key（32 字节，Base64 配置）
    │
    ▼  HKDF-SHA256
    ├── valueKey    info="value"     加密数据
    ├── sivKey      info="siv"       派生确定性 IV
    └── indexKey    info="index"     盲索引分词加密
```

HKDF 的 `info` 参数做用途隔离——即使三把子密钥都从同一个主密钥派生，它们的值也完全不同。

```java
// 伪代码
byte[] valueKey = Hkdf.derive(master, "value",  32);
byte[] sivKey   = Hkdf.derive(master, "siv",    32);
byte[] indexKey = Hkdf.derive(master, "index",  32);
```

### 为什么用 HKDF 而不是直接截断

简单截断（`master[0..16]`、`master[16..32]`）的问题：

- 主密钥只有 32 字节，最多派生出 2 把 16 字节子密钥
- 子密钥之间没有密码学隔离
- 无法扩展用途

HKDF 能从任意长度的主密钥派生出**任意数量**的独立子密钥。

---

## `EncryptionContext`

统一入口：

```java
public class EncryptionContext {
    // 加密并附带掩码
    public String encrypt(String plaintext, SensitiveType maskType);

    // 解密信封
    public String decrypt(String envelope);

    // 静态工具：只取掩码段，不解密
    public static String maskOf(String envelope);
}
```

### 可选依赖

`SensitiveModule`（Jackson 集成）接受 `EncryptionContext` 为**可选**参数：

```java
new SensitiveModule()                    // 只脱敏，不加密
new SensitiveModule(encryptionContext)   // 脱敏 + 加密
```

不配置加密时，`@Sensitive` 只产出掩码，不产出信封。这样"只要脱敏不要加密"的场景不需要配密钥。

---

## 篡改检测

信封里的 MAC 覆盖 ①②③④ 五段。任何一段被改动，解密时 MAC 校验失败。

```java
try {
    context.decrypt(tampered);
} catch (Exception e) {
    // MAC 校验失败
}
```

**注意**：`StoreEncryptor`（`_st:`）的 MODERN 模式**没有完整性校验**——ChaCha20 本身不含 MAC，`_st:` 格式也不带 MAC 段。

这意味着：

- 换错密钥 → 解出乱码，**不抛异常**
- 密文被篡改 → 解出乱码，**不抛异常**

如果存储层需要完整性保护，应该在数据库层用校验和，或者改用 GM 模式（SM4-CBC + HmacSM3 组合有 MAC）。

---

## 相关文档

- [STORAGE.md](STORAGE.md) — `_st:` 存储加密与盲索引
- [MASKING.md](MASKING.md) — 掩码段是怎么算出来的
- [DESIGN.md](DESIGN.md) — 确定性加密的取舍讨论
