# 原生 JS / Node

不依赖任何框架的用法。

## 安装

```bash
npm install @asialjim/sensitive4j
```

```js
// ESM（推荐）
import { bindTemplates, mask, maskedField } from '@asialjim/sensitive4j';

// CommonJS
const { mask } = require('@asialjim/sensitive4j');
```

浏览器 CDN：

```html
<script type="module">
  import { bindTemplates } from 'https://esm.sh/@asialjim/sensitive4j';
</script>
```

## 三种写法，按复杂度选

| 场景 | 方案 |
|---|---|
| 静态页面渲染 | **模板语法**（本节后面） |
| 表单需要回传 | `maskedField` |
| 纯数据展示 | `mask` / `maskDeep` |

## 模板语法

和 Vue 一样的 `{{ }}`，两种形式都支持：

```html
<div id="app">
  <p>姓名：{{ user.name }}</p>
  <p>手机：{{ user.mobile | mask }}</p>
  <p>手机：{{ mask(user.mobile) }}</p>
</div>
```

```js
import { bindTemplates } from '@asialjim/sensitive4j';

const res = await fetch('/api/user/1').then(r => r.json());

bindTemplates(document.querySelector('#app'), { user: res.data });
```

渲染结果：

```html
<p>姓名：张三丰</p>
<p>手机：138****5678</p>
<p>手机：138****5678</p>
```

### 支持三种形式

| 形式 | 例子 |
|---|---|
| 纯路径 | `{{ user.name }}` |
| 过滤器链 | `{{ user.mobile \| mask }}` |
| 函数调用 | `{{ mask(user.mobile) }}` |

自定义过滤器：

```js
bindTemplates(document.querySelector('#app'), { user }, {
  filters: {
    upper: v => String(v ?? '').toUpperCase(),
    mask: v => mask(v)          // 覆盖内置的也行
  }
});
```

```html
<p>{{ user.name | upper }}</p>
```

### 为什么不用 eval

参考实现用 `new Function` 求值整个表达式。那等于把模板当代码执行——模板内容来自后端或用户输入时，XSS 的入口就打开了。

这里只认上表三种形式，全部正则解析，不碰 `eval`：

```html
<!-- 这类不会被执行，原样留在页面上 -->
{{ __pwned() }}
{{ (function(){ ... })() }}
```

复杂表达式在页面 JS 里算好再放进作用域：

```js
bindTemplates(el, {
  user,
  label: user.roles.includes('ADMIN') ? '管理员' : '用户'
});
```

### 性能

只遍历**文本节点**（`TreeWalker` + `SHOW_TEXT`），不遍历所有元素。参考实现的 `querySelectorAll('*')` 在中等规模页面上要遍历几千个节点。

扫描是一次性的。动态插入的内容不会自动处理：

```js
// 列表渲染完再绑一次
list.innerHTML = renderRows(rows);
bindTemplates(list, { rows });
```

## 表单：`maskedField`

输入框里显示掩码，提交时必须是原始信封：

```html
<form id="user-form">
  <input id="mobile" />
  <input id="nickname" />
  <button type="submit">保存</button>
</form>
```

```js
import { maskedField } from '@asialjim/sensitive4j';

const user = (await fetch('/api/user/1').then(r => r.json())).data;

const mobile = maskedField(document.querySelector('#mobile'), user.mobile);
document.querySelector('#nickname').value = user.nickname;

document.querySelector('#user-form').addEventListener('submit', async e => {
  e.preventDefault();

  const payload = { ...user };
  payload.mobile = mobile.value();      // 没改 → 信封；改了 → 新值
  payload.nickname = document.querySelector('#nickname').value;

  await fetch('/api/user/1', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
});
```

| 用户操作 | `value()` | 后端行为 |
|---|---|---|
| 没动 | 原始信封 | 解密还原，字段不变 |
| 改了 | 新值 | 按新值更新 |

其他方法：`mobile.dirty`（是否改过）、`mobile.reset()`（复位）。

### 批量绑定

用 `data-sensitive` 标记：

```html
<form id="user-form">
  <input data-sensitive="mobile" />
  <input data-sensitive="idCard" />
  <input id="nickname" />
</form>
```

```js
import { maskedFields, maskedPayload } from '@asialjim/sensitive4j';

const fields = maskedFields(document.querySelector('#user-form'), user);

document.querySelector('#user-form').addEventListener('submit', async e => {
  e.preventDefault();

  const payload = maskedPayload(user, fields);
  payload.nickname = document.querySelector('#nickname').value;

  await fetch('/api/user/1', { method: 'PUT', body: JSON.stringify(payload) });
});
```

## 纯展示：`maskDeep`

不需要回传的场景，一次性处理整个对象：

```js
import { maskDeep } from '@asialjim/sensitive4j';

const forDisplay = maskDeep(response.data);
render(forDisplay);
```

返回副本，`response.data` 保持不变。**不要拿它提交**——信封被掩码替代后，敏感字段永远更新不了。

## 开发期自检

```js
import { countEnvelopes, isEnvelope } from '@asialjim/sensitive4j';

const data = (await fetch('/api/user/1').then(r => r.json())).data;

console.assert(isEnvelope(data.mobile), 'mobile 应该是信封');
console.assert(countEnvelopes(data) === 2, '应该只有 2 个敏感字段');
console.assert(!JSON.stringify(data).includes('13812345678'));
```

## Node 里用

服务端渲染、CLI、自动化测试都能直接用：

```js
import { isEnvelope } from '@asialjim/sensitive4j';
import assert from 'node:assert';

const res = await fetch('http://localhost:8080/api/user/1').then(r => r.json());

assert.ok(isEnvelope(res.data.mobile), '敏感字段必须返回信封');
assert.ok(!JSON.stringify(res).includes('13812345678'), '响应里不该出现明文');
```

`bindTemplates` / `maskedField` / `maskedFields` 需要 DOM，Node 里别用——它们只在浏览器有意义。
