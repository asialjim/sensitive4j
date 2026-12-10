# sensitive4j

> 敏感数据全链路处理：**接口脱敏**、**存储加密**、**日志脱敏**、**前端还原**，一套注解贯穿。

敏感数据从产生到落库、从接口到日志、从后端到前端，会经过很多环节。每个环节单独处理很容易漏——`sensitive4j` 把整条链路做成一套注解加一行配置。

**密钥永远不出后端。** 前端拿到的是掩码，不是明文。

---

## 它解决什么问题

| 你本来会这么干 | 问题 |
|---|---|
| 每个 DTO 自己写 `maskMobile()` | 规则散落各处，改一次要搜全项目 |
| 数据库存明文手机号 | 一次 SQL 注入就全库泄露 |
| 日志里打完整身份证号 | 日志平台成了最大的泄露源 |
| 给前端返回明文，让前端遮 | 明文已经在浏览器里了，脱敏没有意义 |
| 加解密代码写在 Service 里 | 业务代码被加密逻辑淹没，且容易漏字段 |

---

## 完整链路

```text
数据库 _st:xxx  ──解密──→  实体明文
                            │
                            ├──序列化──→  接口响应 _mask|...|138****5678
                            │                │
                            │                └──→ 前端取第六段展示
                            │                前端原样回传整个信封
                            │
                            └──日志────→  _mask|...|138****5678
                                            （日志平台存，不持有密钥）
```

两个前缀，两套职责，**不混用**：

| 前缀 | 出现在 | 形态 | 能否还原 |
|---|---|---|---|
| `_mask\|` | 接口响应、日志 | 六段信封：`_mask\|mode\|nonce\|cipher\|mac\|mask` | 能（有密钥） |
| `_st:` | 数据库 | 纯密文，无掩码 | 能（有密钥） |

**数据库里绝不出现 `_mask`，接口层绝不出现 `_st:`。** 前者会泄露掩码段，后者说明存储密文漏到了前端。

---

## 特性

**一个注解，三层生效**

```java
@Sensitive(SensitiveType.ChineseMobilePhone)   // 接口 + 日志
@StoreEncrypt(searchable = true)                // 数据库
private String mobile;
```

**八种内置脱敏类型** — `ChineseMobilePhone`、`ChineseCitizenIdCard`、`ChineseName`、`EnglishName`、`BankCard`、`EMail`、`ChineseTellPhone`、`Customer`

**确定性加密（SIV）** — 相同明文加密出相同密文，因此**支持等值查询**。代价是泄露"两个值是否相等"

**盲索引（Blind Index）** — 需要模糊搜索的字段（姓名）额外建索引列，`BIGRAM` 分词后加密，支持 `LIKE` 查询

**三种算法模式** — `MODERN`（ChaCha20 + HMAC-SHA256）、`GM`（SM4 + HMAC-SM3，国密）、可自定义

**前端零解密** — `sensitive4j-js` 只做字符串切分，密钥永远不进浏览器

**四种前端环境** — 原生 JS、Vue 2/3、React、微信小程序

---

## 安装

按需引入，不必全上：

```xml
<!-- 要用注解脱敏，至少引这个 -->
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-core</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 接口 JSON 脱敏 -->
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-jackson</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 存储加密 -->
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-mybatis</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 日志脱敏 -->
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-log</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- Spring Boot 自动配置（可选，手工装配也支持） -->
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-spring</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

前端：

```bash
npm install sensitive4j-js
```

或直接拷贝 `sensitive4j-js/src/` 下的文件——零依赖，浏览器原生 ESM 可用。

---

## 快速开始

### 后端：一个注解

```java
public class UserDto {
    private String name;

    @Sensitive(SensitiveType.ChineseMobilePhone)
    private String mobile;

    @Sensitive(SensitiveType.ChineseCitizenIdCard)
    private String idCard;

    // getter / setter
}
```

接口返回：

```json
{
  "name": "张三丰",
  "mobile": "_mask|MODERN|M5W6iKQeE4Ds1laX|1874LkljsjmpucU|MvMH...|138****5678",
  "idCard": "_mask|MODERN|asnNTtC6uanHlJQz|zCyw...|qbuP...|110101********1234"
}
```

六个段，用 `|` 分隔。前端只需要最后一段。

### 前端：切分，不解密

```js
import { mask } from 'sensitive4j-js';

mask('_mask|MODERN|...|138****5678');     // → '138****5678'
```

Vue：

```vue
<template>
  <span>{{ $mask(user.mobile) }}</span>
</template>
```

React：

```jsx
<SensitiveText value={user.mobile} />
```

### 表单回传：不要清空输入框

这是最容易踩的坑。编辑页面上，掩码是**展示值**，回传时应该**原样回传整个信封**——后端才能解密还原。

```js
import { maskedField } from 'sensitive4j-js';

const mobile = maskedField(input, user.mobile);   // input 显示 138****5678
// 用户没改 → mobile.value() 返回原始信封
// 用户改了 → mobile.value() 返回新值
```

见 [前端文档](sensitive4j-js/docs/)。

### 存储加密

```yaml
sensitive:
  encrypt:
    mode: MODERN
    keys:
      - mode: MODERN
        enc-key: <base64 编码的 32 字节密钥>
```

```java
public class UserEntity {
    @Sensitive(SensitiveType.ChineseName)
    @StoreEncrypt(searchable = true)              // 建盲索引，支持按姓名查
    private String name;

    @Sensitive(SensitiveType.ChineseMobilePhone)
    @StoreEncrypt                                 // 只要加密，不要索引
    private String mobile;
}
```

数据库里：

```text
name    = _st:AQGhyBUzx4SAzRvJLZkTyHr6QXkm5F5D35VM
name_idx= O9w0EN9b                           ← 盲索引 token
mobile  = _st:AQHXiZKyxuPeDa6qlOrrEopA6ABRklV8dS0-avU
```

业务代码完全不用改——MyBatis 拦截器在 `Executor` 层原地加密/解密，`mapper` 里写 `#{name}` 就够了。

---

## 模块

| 模块 | 内容 | 用例数 |
|---|---|---|
| `sensitive4j-core` | 脱敏类型、处理器注册表、加密策略、信封、盲索引 | 56 |
| `sensitive4j-jackson` | `@Sensitive` 注解、序列化器/反序列化器、`SensitiveModule` | 25 |
| `sensitive4j-log` | `SensitiveLog`、Logback `MessageConverter` | 10 |
| `sensitive4j-mybatis` | `@StoreEncrypt`、字段遍历器、`Executor` 拦截器 | 15 |
| `sensitive4j-spring` | 自动配置、`SensitiveProperties`、`SecretKeyRepository` | 10 |
| `sensitive4j-js` | 前端适配（原生/Vue/React/小程序） | 50 |

---

## 设计取向

**密钥不进浏览器。** 前端只拿到掩码和密文，解开也解不出明文。这不是性能考虑，是安全边界。

**确定性加密是取舍，不是缺陷。** 相同明文 → 相同密文，才能做等值查询。代价是泄露"两个值是否相等"——对手机号这类高基数字段，这个代价可以接受；对性别这类低基数字段，不应该加密。

**数据库禁止存掩码。** 掩码是可展示的脱敏值，存进数据库等于把"哪个用户手机号后四位是 1234"公开。

**失败要响。** 密钥缺失、算法不可用、篡改检测失败——全部启动期或调用期抛异常，不降级。

---

## 文档

| 后端 | 内容 |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 总体架构、模块划分、数据流、技术选型 |
| [docs/ENCRYPTION.md](docs/ENCRYPTION.md) | 加密：算法模式、信封结构、密钥派生 |
| [docs/MASKING.md](docs/MASKING.md) | 脱敏：八个类型、处理器注册表、自定义规则 |
| [docs/STORAGE.md](docs/STORAGE.md) | 存储加密：`_st:` 前缀、盲索引、MyBatis 拦截 |
| [docs/LOGGING.md](docs/LOGGING.md) | 日志脱敏：信封输出、Logback 集成 |
| [docs/SPRING.md](docs/SPRING.md) | Spring Boot 自动配置与手工装配 |
| [docs/DESIGN.md](docs/DESIGN.md) | 设计决策与取舍 |

| 前端 | 内容 |
|---|---|
| [sensitive4j-js/README.md](sensitive4j-js/README.md) | 索引与核心 API |
| [docs/vanilla.md](sensitive4j-js/docs/vanilla.md) | 原生 JS |
| [docs/vue.md](sensitive4j-js/docs/vue.md) | Vue 2/3 |
| [docs/react.md](sensitive4j-js/docs/react.md) | React |
| [docs/wx-applet.md](sensitive4j-js/docs/wx-applet.md) | 微信小程序 |

---

## 构建

```bash
mvn test
cd sensitive4j-js && node --test test/*.test.js
```

---

## License

Apache License 2.0 — 见 [LICENSE](LICENSE)
