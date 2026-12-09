# sensitive4j

敏感数据的全链路处理：**脱敏、加密、存储加密、日志、接口响应、前端渲染**。

一句话概括它的设计：**同一份数据在不同位置有不同的形态，每个位置只用它该看到的那个形态。**

## 数据流

```text
                    数据库
                      │  _st:xxx                     只有密文
                      │  （StoreEncryptInterceptor 解密）
                      ▼
                    实体
                      │  13812345678                 明文
                      │
        ┌─────────────┴─────────────┐
        │                           │
        ▼ 序列化                     ▼ 日志
   接口响应                      日志文件 / ELK
   _mask|MODE|nonce|cipher|mac|138****5678
        │                           │
        ▼ 前端 mask()                ▼ 检索方按需解码
   页面展示                      还原原文
   138****5678                      │
        │                           （不持有密钥）
        ▼ 原样回传整个信封
   接口请求
   _mask|MODE|nonce|cipher|mac|138****5678
        │  反序列化解密
        ▼
   实体 13812345678 ──→ 加密写库 ──→ 数据库 _st:yyy
```

## 两个前缀，两套职责

| 前缀 | 出现位置 | 内容 | 能否还原 |
|---|---|---|---|
| `_mask\|` | **接口层 + 日志** | 密文 + 掩码 | 能，需密钥 |
| `_st:` | **只在数据库** | 纯密文 | 能，需密钥 |

**数据库里禁止出现 `_mask`**——它是传输层格式，带着展示用的掩码段，落库等于把展示信息也存了。反过来，接口层也绝不出现 `_st:`。

## 模块

```text
sensitive4j/
├── sensitive4j-core          脱敏算法、加密策略、盲索引 —— 零框架依赖
├── sensitive4j-jackson       @Sensitive：明文 ⇄ _mask 信封（JSON/XML/YAML/CBOR 通用）
├── sensitive4j-log           日志脱敏：输出可还原的信封
├── sensitive4j-mybatis       @StoreEncrypt：字段透明加解密 + 模糊查询索引
├── sensitive4j-spring        自动装配、配置绑定
└── sensitive4j-js            前端：_mask 信封 → 展示掩码（JS / Vue / React / 小程序）
```

| 模块 | 依赖 | 作用层 |
|---|---|---|
| `sensitive4j-core` | 只有 SLF4J + commons-lang3 | 无 |
| `sensitive4j-jackson` | Jackson 3（`provided`） | 序列化 |
| `sensitive4j-log` | logback（`provided`） | 日志 |
| `sensitive4j-mybatis` | MyBatis（`provided`） | ORM |
| `sensitive4j-spring` | Spring Boot | 装配 |
| `sensitive4j-js` | **零依赖** | 浏览器 |

## 快速开始

### 后端

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-spring</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

```yaml
sensitive:
  encrypt:
    # 默认 MODERN（ChaCha20-Poly1305，JDK 自带）；GM 需要 bcprov-jdk18on
    mode: MODERN
    keys:
      - mode: MODERN
        enc-key: ${SENSITIVE_ENC_KEY}      # Base64，32 字节
    blind-index-granularity: BIGRAM
    token-length: 8
```

```java
public class UserDto {

    @Sensitive(SensitiveType.ChineseMobilePhone)
    private String mobile;          // 接口响应/日志：_mask 信封

    @StoreEncrypt(searchable = true)
    private String name;            // 数据库：_st: 密文 + 盲索引列 nameIdx
}
```

### 前端

```bash
npm install @asialjim/sensitive4j
```

```js
import { mask } from '@asialjim/sensitive4j';

mask('_mask|MODERN|...|138****5678');   // '138****5678'
```

### 各前端环境

| 环境 | 入口 | 写法 | 文档 |
|---|---|---|---|
| 原生 JS / Node | `@asialjim/sensitive4j` | `mask(x)` | [README](sensitive4j-js/README.md) |
| Vue 3 | `@asialjim/sensitive4j/vue` | `{{ $mask(x) }}` | 同上 |
| Vue 2 | `@asialjim/sensitive4j/vue` | `{{ x \| mask }}` | 同上 |
| React | `@asialjim/sensitive4j/react` | `<SensitiveText value={x} />` | 同上 |
| 微信小程序 | `sensitive.wxs` | `{{ sensitive.mask(x) }}` | 同上 |

## 前端回传：最容易踩的坑

后端返回的信封里带着密文和掩码。**前端展示时取掩码，提交时必须原样回传信封。**

```js
const form = response.data;              // ✓ 信封完整
form.nickname = 'newname';
await fetch('/api/user/1', { body: JSON.stringify(form) });
```

```js
await fetch('/api/user/1', {
  body: JSON.stringify(maskDeep(response.data))   // ✗ 信封被掩码替代
});
```

后端收到 `138****5678` 会当成"用户没改这个字段"，库里原值不变。数据不会坏，但**敏感字段永远更新不了**。

如果不回传信封、只回传裸掩码，`@Sensitive` 的 `masked` 策略会决定怎么处理：

```java
@Sensitive(SensitiveType.ChineseMobilePhone)
private String mobile;      // 默认 Masked.NULL：掩码 → null → ORM 跳过更新

@Sensitive(value = ..., masked = Masked.REJECT)
private String strictField; // 提交里出现掩码值直接报错
```

## 配置

```yaml
sensitive:
  encrypt:
    mode: MODERN                       # MODERN / GM
    keys:
      - mode: MODERN
        enc-key: ${SENSITIVE_ENC_KEY}
        # mac-key: ...                 # 仅 GM 需要
      - mode: GM                       # 可同时配多个模式，切算法时老数据仍可读
        enc-key: ${SENSITIVE_GM_ENC_KEY}
        mac-key: ${SENSITIVE_GM_MAC_KEY}
    blind-index-granularity: BIGRAM    # UNIGRAM / BIGRAM / TRIGRAM
    token-length: 8
```

**密钥不设默认值**。缺失时启动失败——一个"加密了但密钥是默认值"的系统，比不加密更危险。

## 需要自备的东西

### `SecretKeyRepository`

密钥从哪来（配置、KMS、Vault、HSM）是部署决定。配了 `sensitive.encrypt.keys` 时 starter 会自动装配一个从配置读的实现，需要接 KMS 就自己声明一个 `@Bean`。

### 密钥保护

整个体系的安全强度取决于这一件事。日志里带的是**可还原**的信封——攻击者拿到日志能看，但解不开；要解密得先拿到密钥。

所以请：

- 密钥从环境变量/密钥管理注入，不进代码库、不进配置文件的明文
- 生产与测试用不同密钥
- 轮换密钥时保留旧密钥一段时间，否则历史数据读不出来

## 文档

| 文档 | 内容 |
|---|---|
| [sensitive4j-core/README.md](sensitive4j-core/README.md) | 脱敏算法、加密策略、盲索引 |
| [sensitive4j-jackson/README.md](sensitive4j-jackson/README.md) | `@Sensitive` 与 Jackson 集成 |
| [sensitive4j-log/README.md](sensitive4j-log/README.md) | 日志脱敏 |
| [sensitive4j-mybatis/README.md](sensitive4j-mybatis/README.md) | `@StoreEncrypt` 与盲索引 |
| [sensitive4j-spring/README.md](sensitive4j-spring/README.md) | 自动装配与配置 |
| [sensitive4j-js/README.md](sensitive4j-js/README.md) | 前端：JS / Vue / React / 小程序 |
| [demo4j](../demo4j/) | 可运行示例 |

## 设计取舍

几处刻意的选择，都有明确的代价：

**确定性加密泄露"两个值是否相等"**。存储加密的 IV 由明文算出（SIV），相同明文得相同密文——这是等值查询能工作的前提。代价是攻击者拿到整张表能看出哪些用户身份证号相同，即使解不开任何一个。无法接受这个泄露的字段，用传输层的随机 nonce 加密。

**日志输出可还原的信封**。掩码搜不到具体记录，日志的价值就废了一半。安全强度靠密钥保护，不靠日志格式——攻击者拿到日志解不开，要解密得先攻破应用。

**前端不解密**。密钥一旦到浏览器就等于公开。需要看原文的场景（客服核实、日志检索）都在服务端完成。

**BouncyCastle 是可选依赖**。只用 MODERN（ChaCha20-Poly1305，JDK 自带）就不必拖着 8MB 的国密库。选 GM 却没引入时，启动期明确报错而不是运行到第一次加密才炸。

**密钥不设默认值**。缺失时启动失败。一个"加密了但密钥是默认值"的系统，比不加密更危险。

**脱敏校验不通过时原样返回**。给一个明显不是手机号的字符串打码，结果既没有展示价值，又掩盖了数据本身的问题。

## 构建

```bash
mvn -Dmaven.repo.local=<可写仓库> clean test

cd sensitive4j-js && npm test
```

本机 `~/.m2` 只读，必须指定可写的本地仓库。

## 许可证

Apache-2.0
