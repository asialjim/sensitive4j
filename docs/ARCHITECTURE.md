# sensitive4j 架构

## 定位

`sensitive4j` 解决**敏感数据在流转过程中的保护**，覆盖三个环节：

```text
存储（数据库）  →  接口（JSON）  →  日志（文本）
   密文           信封+掩码        信封+掩码
```

它不做密钥管理（那是 KMS 的事），不做访问控制（那是认证授权的事），只做"数据在某个介质上应该长什么样"。

## 技术选型

| 决策 | 选择 | 理由 |
|---|---|---|
| JSON 集成 | Jackson 3 `Module` | Jackson 3 移除了 `@JacksonAnnotationsInside`，只能走 `Module` |
| ORM 集成 | MyBatis `Executor` 拦截器 | 原地修改参数与结果，返回原生对象，不代理 Mapper |
| 日志集成 | SLF4J + Logback `MessageConverter` | 不在业务代码里加装饰 |
| 加密算法 | ChaCha20-Poly1305 或 SM4-CBC | MODERN 走 JDK 自带，GM 需要 BouncyCastle |
| 密钥派生 | HKDF-SHA256 | 一个主密钥派生三把用途隔离的子密钥 |
| 前端 | 零依赖 ESM | 只做字符串切分，不需要库 |
| 确定性 | SIV（synthetic IV） | 相同明文同密文，支持等值查询 |

## 模块结构

```text
sensitive4j/
├── sensitive4j-core/       脱敏类型 + 加密策略 + 信封 + 盲索引（无框架依赖）
├── sensitive4j-jackson/    @Sensitive 注解 + 序列化器 + SensitiveModule
├── sensitive4j-log/        SensitiveLog + Logback MessageConverter
├── sensitive4j-mybatis/    @StoreEncrypt + StoreEncryptInterceptor
├── sensitive4j-spring/     Spring Boot 自动配置
└── sensitive4j-js/         前端适配（JavaScript，非 Java 模块）
```

分层：

```text
┌──────────────────────────────────────────────────┐
│  sensitive4j-spring      自动配置，把下面几个连起来  │
├──────────────────────────────────────────────────┤
│  sensitive4j-jackson  │  -log   │  -mybatis        │  ← 框架适配层
├──────────────────────────────────────────────────┤
│  sensitive4j-core        类型、策略、信封、盲索引     │  ← 无框架依赖
└──────────────────────────────────────────────────┘
```

`core` 不知道 Jackson、不知道 MyBatis、不知道 Logback。它只定义：

- `SensitiveType` — 脱敏类型枚举（8 种，含正则 + 左右保留位数）
- `SensitiveHandler` — 处理器抽象 + 注册表
- `EncryptionStrategy` — 加密策略接口
- `EncryptionResult` — `_mask|` 信封
- `StoreEncryptor` — `_st:` 存储加密
- `BlindIndexTokenizer` — 盲索引分词

## 数据流

### 写入：实体 → 数据库

```text
Service 层  user.setMobile("13812345678")
                │
                ▼
        UserEntity.mobile = "13812345678"          ← 业务代码看到明文
                │
                ▼  MyBatis Executor 拦截器
        StoreEncryptor.encrypt("13812345678")
                │
                ▼
        "…_st:AQHXiZKyxuPeDa6qlOrrEopA…"            ← 参数被原地替换
                │
                ▼
        数据库存密文
```

### 读取：数据库 → 实体

```text
数据库读回 _st:AQHXiZKyxuPe...
        │
        ▼  MyBatis Executor 拦截器
StoreEncryptor.decrypt(...)
        │
        ▼
UserEntity.mobile = "13812345678"                  ← 业务代码拿到明文
```

**关键**：加密/解密在 `Executor` 层原地修改参数与返回对象，不是代理 Mapper。所以 Mapper 接口的方法签名不变、返回类型不变、业务代码完全无感。

### 输出：实体 → JSON

```text
UserEntity.mobile = "13812345678"
        │
        ▼  Jackson SensitiveModule
        │  （ValueSerializerModifier 识别 @Sensitive）
        ▼
EncryptionContext.encrypt(plain, maskType)
        │
        ▼
"_mask|MODERN|nonce|cipher|mac|138****5678"
```

### 回传：JSON → 实体

```text
前端回传 "_mask|MODERN|nonce|cipher|mac|138****5678"
        │
        ▼  Jackson SensitiveDeserializer
EncryptionContext.decrypt(envelope)
        │
        ▼
UserEntity.mobile = "13812345678"
```

**反序列化必须能解密**：因为前端回传的可能是完整信封（用户没改字段），也可能是新值（用户改了）。前者要解密还原，后者直接用。

### 日志

```text
log.debug("创建用户: {}", user)
        │
        ▼  SensitiveLog.fmt(user)
        │  （内部用独立的 JsonMapper，带 SensitiveModule）
        ▼
创建用户: {"mobile":"_mask|MODERN|...|138****5678", ...}
```

## 信封结构

`_mask|` 六段：

```text
_mask | MODERN | nonce | cipher | mac | mask
  ①       ②       ③       ④      ⑤     ⑥
```

| 段 | 内容 | 长度 |
|---|---|---|
| ① | 固定字面量 `_mask` | 5 |
| ② | 算法模式（`MODERN` / `GM`） | 变长 |
| ③ | IV / nonce | 16 字节 Base64 |
| ④ | 密文 | 变长 Base64 |
| ⑤ | MAC（HMAC-SHA256 截断） | 16 字节 Base64 |
| ⑥ | 掩码展示值 | 变长 |

**末尾不加分隔符**——否则 `split("\\|", -1)` 会多出一段空字符串，导致段数判断失效。

## 密钥体系

```text
主密钥（enc-key，32 字节）
    │
    ▼  HKDF-SHA256，用 info 参数做用途隔离
    ├── valueKey   ← 加密数据
    ├── sivKey     ← 派生确定性 IV
    └── indexKey   ← 盲索引分词加密
```

**三把子密钥分开**，因为：

- `valueKey` 泄露不意味着能伪造盲索引
- `sivKey` 只用于派生 IV，即使泄露也不直接暴露明文
- `indexKey` 用于等值查询的 token，需要与其他隔离

## 依赖关系

```text
                    standard4j
                        ↑
    ┌───────────────────┼───────────────────┐
    │                   │                   │
sensitive4j-core   web4j               cache4j
    ↑
    ├── sensitive4j-jackson   （+ Jackson 3）
    ├── sensitive4j-log       （+ SLF4J / Logback）
    ├── sensitive4j-mybatis   （+ MyBatis）
    └── sensitive4j-spring    （+ Spring Boot，聚合上面所有）
```

`sensitive4j-core` 依赖 `standard4j` 的 `MaskRule` / `ResCode`，零第三方依赖。

## 算法模式

| 模式 | 对称加密 | MAC | 依赖 |
|---|---|---|---|
| `MODERN` | ChaCha20 | HMAC-SHA256 | JDK 自带 |
| `GM` | SM4-CBC | HmacSM3 | BouncyCastle（optional） |

`AlgorithmMode` 枚举里两个值分别是 `GM("GM", "国密算法(SM4-SM3)", "SM4", "HmacSM3")` 和 `MODERN("MODERN", "现代算法(ChaCha20-Poly1305)", "ChaCha20", "ChaCha20")`。

**没有 BouncyCastle 时选 `GM` 会启动失败**——不降级到 MODERN，因为那是静默的安全降级。

## 前端

```text
sensitive4j-js/
├── src/core.js          mask / isEnvelope / maskDeep / countEnvelopes
├── src/index.js         re-export + dom + template
├── src/adapters/
│   ├── dom.js           maskedField / maskedFields / maskedPayload
│   ├── template.js      bindTemplates（不用 eval）
│   ├── vue.js           SensitivePlugin / useSensitive
│   ├── react.js         useSensitive / SensitiveText
│   └── sensitive.wxs    微信小程序
```

**零依赖、零构建**。浏览器原生 ESM 可用，小程序走 `.wxs`。

## 与 demo4j 的关系

`demo4j/sensitive4j-demo` 是完整可运行示例，包含：

- H2/SQLite 数据库，能看到 `_st:` 密文
- 三个前端页面（原生 JS / Vue / React）
- 盲索引对照演示（明文查不到，token 查得到）

[demo4j README](../../demo4j/README.md)
