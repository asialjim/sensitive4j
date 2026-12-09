# sensitive4j-mybatis

`@StoreEncrypt`：字段级透明加解密 + 模糊查询索引。

```java
public class UserEntity {

    @StoreEncrypt
    private String idCard;                      // 只加密，支持 = 查询

    @StoreEncrypt(searchable = true)
    private String name;                        // 加密 + 盲索引，支持 LIKE 查询
    private String nameIdx;                     // 索引列，默认字段名 + Idx
}
```

写库自动加密成 `_st:` 密文，读库自动解密成明文。业务代码不用感知。

## 为什么用 Interceptor 而不是 Mapper 代理

参考实现给每个 Mapper 套动态代理，三个问题：

| 问题 | 具体表现 |
|---|---|
| 返回反射拷贝的新实例 | `==` 判等、子类判断、懒加载都可能出意外 |
| `String` 返回值要方法上的注解 | 但注解只允许 `FIELD` |
| 启动开销与 Mapper 数量线性相关 | |

拦截 `Executor` 没有这些问题：参数与结果**原地修改**，业务拿到的就是 MyBatis 本来生成的那个对象。

```java
@Signature(type = Executor.class, method = "update", args = {...})
@Signature(type = Executor.class, method = "query",  args = {...})
```

不拦截 `ResultSetHandler`——那一层拿到的是 JDBC 的 `ResultSet`，还没映射成对象。

## 失败时中断

```java
catch (RuntimeException e) {
    throw new IllegalStateException("存储加密失败，已中断写操作", e);
}
```

加密失败如果降级成写明文，后果比 SQL 报错严重得多——明文进库，而且是静默的。

## 递归遍历

MyBatis 的入参很少是裸实体：`update(entity)` / `update(@Param...)`（Map）/ `insertBatch(List)`。全部支持。

- 展开集合、数组、Map（Map 只处理 value——`@Param` 的 key 是参数名）
- `IdentityHashMap` 去重：同一对象出现多次只处理一次，同时防循环引用
- 深度上限 16
- 跳过 JDK 与框架包（扫 `String` 的字段纯属浪费）

## 盲索引

```java
@StoreEncrypt(searchable = true, blindIndexField = "mobileIndex")
private String mobile;
```

默认索引字段是原字段名 + `Idx`。缺少对应字段时只 warn，加密照常进行——索引是"能不能模糊查询"的问题，不该让写操作失败。

查询侧：

```java
List<String> tokens = storeCipher.queryTokens("三丰");
// [" t1 ", " t2 "]  → WHERE name_idx LIKE '%' || ? || '%'
```

token 两侧带空格，避免 `LIKE` 跨 token 边界误匹配。粒度 `BIGRAM` 时关键词至少 2 个字。

## 依赖

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-mybatis</artifactId>
</dependency>
```

MyBatis 为 `provided`。需要 `StoreCipher` 已就绪（即配了 `sensitive.encrypt.keys`）。
