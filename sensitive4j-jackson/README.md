# sensitive4j-jackson

`@Sensitive` 的 Jackson 实现。

```java
JsonMapper mapper = JsonMapper.builder()
        .addModule(new SensitiveModule(encryptionContext))
        .build();
```

## 两种模式

| 构造 | 序列化结果 | 反序列化 |
|---|---|---|
| `new SensitiveModule(context)` | `_mask|...|138****5678` 信封 | 信封 → 解密成明文 |
| `new SensitiveModule()` | `138****5678` 纯掩码 | 掩码 → 按 `Masked` 策略 |

**推荐带 `EncryptionContext`**：前端拿到信封，展示时取掩码，提交时原样回传，后端能还原。不带的话前端只能拿到掩码，回传后字段会被置空。

`sensitive4j-spring` 会自动传入加密门面。

## 必须是 Module，不能靠注解

Jackson 3 **移除了 `@JacksonAnnotationsInside`**，字段上标 `@JsonSerialize` 内嵌在自定义注解里不再生效——实测三种写法输出全是明文且不报错。

所以 `SensitiveModule` 是必需的。**忘了注册就完全没有防护**，这一点没有任何运行时提示。

## 格式无关

模块作用于 `BeanPropertyWriter`，在格式层之上。同一份 `@Sensitive` 在 JSON、XML、YAML、CBOR、Smile 下都生效——测试里有 XML / YAML 的往返验证。

## 注解

```java
@Sensitive(SensitiveType.ChineseMobilePhone)
private String mobile;

// 自定义类型
@Sensitive(value = SensitiveType.Customer, prefix = 2, suffix = 2, regex = "^[A-Z]{2}\\d{4}$")
private String employeeNo;

// 拒绝掩码回传
@Sensitive(value = SensitiveType.ChineseMobilePhone, masked = Masked.REJECT)
private String strict;
```

| `Masked` | 行为 | 适用 |
|---|---|---|
| `NULL`（默认） | 掩码 → null，ORM 跳过更新 | 常规表单 |
| `REJECT` | 抛异常 | 创建接口 |
| `KEEP` | 原样保留掩码串 | 纯展示 DTO |

## 依赖

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-jackson</artifactId>
</dependency>
```

Jackson 3（`tools.jackson.core`）为 `provided`。
