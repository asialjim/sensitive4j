# React

## 安装

```bash
npm install @asialjim/sensitive4j
```

`react` 是可选 peer dependency，`>=17` 都支持。

## 组件方式

```jsx
import { SensitiveText } from '@asialjim/sensitive4j/react';

function UserCard({ user }) {
  return (
    <div>
      <p>手机号：<SensitiveText value={user.mobile} /></p>
      <p>身份证：<SensitiveText value={user.idCard} /></p>
    </div>
  );
}
```

`SensitiveText` 渲染成一个 `<span>`，可以换标签：

```jsx
<SensitiveText value={user.mobile} as="strong" className="mobile" />
```

**它是纯展示组件**——传原始信封进去，内部取掩码。表单提交不要用它。

## Hook 方式

```jsx
import { useSensitive } from '@asialjim/sensitive4j/react';

function UserCard({ user }) {
  const { mask } = useSensitive();

  return (
    <div>
      <p>手机号：{mask(user.mobile)}</p>
      <p>身份证：{mask(user.idCard)}</p>
    </div>
  );
}
```

`useSensitive()` 返回的 `mask` / `maskDeep` 引用稳定（内部包了 `useCallback`），可以安全放进 `useEffect` 的依赖数组。

## 整个列表

```jsx
import { useMemo } from 'react';
import { useSensitive } from '@asialjim/sensitive4j/react';

function UserList({ users }) {
  const { maskDeep } = useSensitive();

  // 只在 users 变化时重算
  const displayUsers = useMemo(() => maskDeep(users), [users, maskDeep]);

  return (
    <ul>
      {displayUsers.map(u => (
        <li key={u.id}>{u.name} — {u.mobile}</li>
      ))}
    </ul>
  );
}
```

## 表单：编辑页的标准写法

输入框显示掩码，提交时必须是原始信封。用两个 `useMemo` 就够了。

```jsx
import { useEffect, useMemo, useState } from 'react';
import { useSensitive } from '@asialjim/sensitive4j/react';

function EditUser({ userId }) {
  const { mask } = useSensitive();

  const [original, setOriginal] = useState(null);   // 后端原样响应，提交时用
  const [mobileInput, setMobileInput] = useState('');
  const [nickname, setNickname] = useState('');

  // 展示值：信封 → 掩码
  const mobileDisplay = useMemo(
    () => mask(original?.mobile),
    [original, mask]
  );

  // 提交值：没改返回信封，改了返回新值
  const mobilePayload = useMemo(
    () => (mobileInput === mobileDisplay ? original?.mobile : mobileInput),
    [mobileInput, mobileDisplay, original]
  );

  useEffect(() => {
    fetch(`/api/user/${userId}`)
      .then(r => r.json())
      .then(res => {
        setOriginal(res.data);
        setNickname(res.data.nickname);
      });
  }, [userId]);

  // 拿到响应后再初始化输入框
  useEffect(() => {
    if (mobileDisplay !== undefined)
      setMobileInput(mobileDisplay);
  }, [mobileDisplay]);

  async function onSubmit(e) {
    e.preventDefault();

    const payload = {
      ...original,
      mobile: mobilePayload,
      nickname
    };

    await fetch(`/api/user/${userId}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
  }

  return (
    <form onSubmit={onSubmit}>
      <label>
        手机号
        <input value={mobileInput} onChange={e => setMobileInput(e.target.value)} />
      </label>
      <label>
        昵称
        <input value={nickname} onChange={e => setNickname(e.target.value)} />
      </label>
      <button type="submit">保存</button>
    </form>
  );
}
```

`mobilePayload` 是关键：

| `mobileInput` | `mobilePayload` | 后端行为 |
|---|---|---|
| 等于掩码（没改） | 原始信封 | 解密还原，字段不变 |
| 不等于掩码（改了） | 用户输入的新值 | 按新值更新 |

判断依据是 `mobileDisplay` 而不是硬编码的字符串——后端换了掩码规则也不用改前端。

### 为什么不用受控组件直接绑 maskDeep 结果

```jsx
const [form, setForm] = useState(maskDeep(response.data));   // ✗
```

提交时信封全被掩码替代，后端只会当成"用户没改"——敏感字段永远更新不了。

## TypeScript

包没带 `.d.ts`，自己声明：

```ts
declare module '@asialjim/sensitive4j' {
  export function mask<T>(value: T): T;
  export function isEnvelope(value: unknown): boolean;
  export function maskDeep<T>(data: T, depth?: number): T;
  export function countEnvelopes(data: unknown): number;
}

declare module '@asialjim/sensitive4j/react' {
  import type { ReactNode } from 'react';

  export function useSensitive(): {
    mask: <T>(value: T) => T;
    maskDeep: <T>(data: T) => T;
  };

  export function SensitiveText(props: {
    value: unknown;
    as?: keyof JSX.IntrinsicElements;
    [key: string]: unknown;
  }): ReactNode;
}
```

## 性能

`SensitiveText` 内部用 `useMemo` 缓存结果，只在 `value` 变化时重算。

`maskDeep` 处理大列表时建议包 `useMemo`——深拷贝的成本与数据规模线性相关：

```jsx
const displayUsers = useMemo(() => maskDeep(users), [users, maskDeep]);
```
