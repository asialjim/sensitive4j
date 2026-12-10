# 存储加密（`_st:`）

数据库里存的是 `_st:` 前缀的密文，业务代码完全无感——MyBatis 拦截器在 `Executor` 层做原地转换。

---

## `_st:` 格式

```text
_st:AQHXiZKyxuPeDa6qlOrrEopA6ABRklV8dS0-avU
└┬─┘└──────────── Base64 URL-safe 无填充 ────────────┘
 前缀
```

**只有一段**，没有掩码段，没有 MAC 段。

| 对比 | `_mask\|` 信封 | `_st:` |
|---|---|---|
| 段数 | 6 | 1 |
| 掩码 | 有 | **无** |
| MAC | 有 | **无**（MODERN 模式） |
| 确定性 | 否 | **是**（SIV） |

**数据库绝不能存 `_mask`** ——那会泄露掩码段（哪个用户手机号后四位是 1234）。

---

## `@StoreEncrypt`

```java
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface StoreEncrypt {
    boolean searchable() default false;        // 是否建盲索引
    String blindIndexField() default "";        // 索引列的字段名
}
```

用法：

```java
public class UserEntity {
    @Sensitive(SensitiveType.ChineseName)
    @StoreEncrypt(searchable = true)                  // 建索引
    private String name;

    @Sensitive(SensitiveType.ChineseMobilePhone)
    @StoreEncrypt                                     // 只加密
    private String mobile;
}
```

### 双注解的配合

```java
@Sensitive(...)      →  接口层：_mask 信封 + 日志脱敏
@StoreEncrypt        →  数据库：_st: 密文
```

两个注解各管一层，可以单独使用：

- 只要接口脱敏 → 只写 `@Sensitive`
- 只要存储加密 → 只写 `@StoreEncrypt`
- 两层都要 → 都写

---

## 盲索引

### 问题

确定性加密让等值查询成为可能：

```sql
SELECT * FROM demo_user WHERE name = '_st:AQHXiZ...';   -- 精确匹配，可以
SELECT * FROM demo_user WHERE name LIKE '%三丰%';        -- 模糊搜索，不行
```

`LIKE` 需要比较部分内容，而密文没有"部分"的概念。

### 方案：额外存一列 token

```text
name    = _st:AQGhyBUzx4SAzRvJLZkTyHr6QXkm5F5D35VM     ← 完整密文
name_idx= O9w0EN9b                                      ← 盲索引 token
```

**索引列存的是分词后的 token，每个 token 也是加密的。**

查询时：

```sql
SELECT * FROM demo_user WHERE name_idx LIKE '%' || #{token} || '%'
```

`#{token}` 由业务代码算出（同样的分词 + 同样的密钥），所以能匹配。

### 分词粒度

```java
public enum BlindIndexGranularity {
    UNIGRAM(1),      // 单字：张 / 三 / 丰
    BIGRAM(2),       // 双字：张三 / 三丰
    TRIGRAM(3);      // 三字：张三丰
}
```

| 粒度 | token 数 | 能匹配 | 泄露 |
|---|---|---|---|
| `UNIGRAM` | n | 单字 | 多（字频可统计） |
| `BIGRAM` | n-1 | 双字 | 中 |
| `TRIGRAM` | n-2 | 三字 | 少 |

**推荐 `BIGRAM`**：中文双字组合已经足够区分（"张三" vs "李四"），token 数量增长可控。

`TRIGRAM` 对两个字的名字（"张三"）只产生一个 token，查询会退化。

### 为什么 token 也要加密

如果 token 是明文（`张三` → `张`,`张三`,`三丰`），那索引列本身就是明文数据的影子——攻击者通过 token 能重建出原文的一部分。

用 `indexKey` 加密后，token 之间没有可比较的明文结构，但**相同的 token 仍然相同**（确定性），所以 `LIKE` 能工作。

### 泄露分析

盲索引会泄露：

- 两个姓名是否共享某个双字组合
- 姓名的长度（token 数量 ≈ 长度 - 1）

不会泄露：

- 姓名的具体内容
- 完整的字频分布（因为 token 是加密的）

这是**可搜索加密的固有权衡**，没有免费方案。

---

## MyBatis 拦截器

```java
@Intercepts({
    @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
    @Signature(type = Executor.class, method = "query",
               args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class})
})
public class StoreEncryptInterceptor implements Interceptor { }
```

### 为什么拦 `Executor` 而不是 Mapper

| 方案 | 问题 |
|---|---|
| Mapper 代理 | 要生成代理对象，返回类型可能被包装 |
| `StatementHandler` | 只能拿到 SQL 字符串和参数数组，拿不到实体对象的字段信息 |
| **`Executor`** | 拿得到参数对象和返回对象，**原地修改**，返回原生类型 |

`Executor` 层是最合适的：

- 参数对象（`UserEntity`）能直接反射读写字段
- 返回结果（`List<UserEntity>`）也是原生对象
- 业务代码、Mapper 接口、XML 都不用改

### 遍历机制：`StoreEncryptWalker`

```java
public class StoreEncryptWalker {
    private static final int MAX_DEPTH = 16;
    // 用 IdentityHashMap 去重（避免同一对象被处理两次）
    // 跳过 JDK 包和框架包（java.*、javax.*、org.springframework.* 等）
}
```

三个要点：

1. **`IdentityHashMap` 去重**——同一个对象在参数里出现多次只处理一次，避免循环引用导致的无限递归
2. **`MAX_DEPTH = 16`**——深度限制，兜底防爆栈
3. **跳过 JDK/框架包**——只遍历业务对象，不深入 `String` 内部、不碰 Spring 的代理对象

### 双向处理

```text
update / query 前：  实体明文  →  _st: 密文（写进参数对象）
query 返回后：       _st: 密文 →  实体明文（写进返回对象）
```

`query` 要做两次：拦截前加密参数（`WHERE` 条件里的明文），拦截后解密结果。

---

## 幂等性

```java
public static boolean isStoreCipher(String data) {
    return Objects.nonNull(data) && data.startsWith(PREFIX);
}
```

加密前先判断是否已经是密文：

```java
if (StoreEncryptor.isStoreCipher(value))
    return value;              // 已经是密文，跳过

return encrypt(value);
```

这保证了：

- 重复拦截不会双重加密
- 从数据库读出的密文再次经过写路径时不会被二次加密

---

## 精度问题

`@StoreEncrypt` 只适用于 **`String` 字段**。数字、日期、布尔值不能存储加密——加密后无法做范围查询、排序、聚合。

需要加密的数字（如工资金额），存成字符串类型的密文列——但这意味着**放弃数值运算能力**。如果既要加密又要范围查询，需要更复杂的方案（保序加密、同态加密），`sensitive4j` 不提供。

---

## 明文完整性

**MODERN 模式的 `_st:` 没有 MAC**。

这意味着：

- 换错密钥 → 解出乱码，**不抛异常**
- 密文被篡改 → 解出乱码，**不抛异常**

如果存储层需要完整性保护：

- 改用 `GM` 模式（SM4-CBC + HmacSM3 有 MAC）
- 或在数据库层加校验和

测试里断言的是"解出乱码"，而不是"抛异常"——这是实现决定的，不是缺陷。

---

## 完整示例

```java
// 实体
public class UserEntity {
    private Long id;

    @Sensitive(SensitiveType.ChineseName)
    @StoreEncrypt(searchable = true)
    private String name;

    @Sensitive(SensitiveType.ChineseMobilePhone)
    @StoreEncrypt
    private String mobile;
}

// Mapper —— 完全不感知加密
@Mapper
public interface UserMapper {
    @Insert("INSERT INTO demo_user (name, mobile) VALUES (#{name}, #{mobile})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserEntity user);

    @Select("SELECT * FROM demo_user WHERE name_idx LIKE '%' || #{token} || '%'")
    List<UserEntity> findByNameToken(String token);
}

// 使用
UserEntity u = new UserEntity();
u.setName("张三丰");
u.setMobile("13812345678");
mapper.insert(u);           // 拦截器自动加密

UserEntity back = mapper.selectById(u.getId());   // 拦截器自动解密
back.getName();             // "张三丰"
```

数据库里：

```sql
SELECT name, mobile FROM demo_user;
-- _st:AQGhyBUzx4SAzRvJLZkTyHr6QXkm5F5D35VM
-- _st:AQHXiZKyxuPeDa6qlOrrEopA6ABRklV8dS0-avU
```

---

## 相关文档

- [ENCRYPTION.md](ENCRYPTION.md) — SIV 确定性加密
- [ARCHITECTURE.md](ARCHITECTURE.md) — 数据流图示
- [DESIGN.md](DESIGN.md) — 为什么拦 `Executor`
