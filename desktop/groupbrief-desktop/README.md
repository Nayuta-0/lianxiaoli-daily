# 连小理日报 · 桌面网页端

大连理工大学 · 群消息智能整理。

## 运行

```powershell
$env:HOST = '127.0.0.1'
$env:PORT = '8790'
npm start
```

然后打开 `http://127.0.0.1:8790/`。

## 网关

桌面端通过 OneBot v11 正向 WebSocket 读取群消息，支持 NapCat、SnowLuma 等网关：

- 自动读取 `config/onebot11_*.json`（NapCat）或 `config/onebot_<QQ>.json`（SnowLuma）
- 可以用 `ONEBOT_WS` / `ONEBOT_TOKEN` 显式指定，或用 `ONEBOT_ROOT` 指定网关目录
- 也可以在网页端「OneBot 网关设置」中填写 NapCat 或 SnowLuma 的安装目录

如果网关未登录或未监听，页面会停留在网关引导页，不会把旧消息当成新消息。

## AI 总结

「一键收集并总结」会调用本机 WorkBuddy CLI。需要已经安装并登录 WorkBuddy；可用 `WORKBUDDY_CLI`、`WORKBUDDY_NODE`、`WORKBUDDY_MODEL` 指定 CLI、Node 和模型（默认 `kimi-k2.5`）。未安装时其他功能仍可正常使用。

## 数据

- 数据目录：`%LOCALAPPDATA%\GroupBriefDesktop`
- 本地页面：`http://127.0.0.1:8790/`
- 通知点击后置底；手动刷新或重新总结后恢复未读。
- 多群筛选会保留在浏览器本地。

## 校训

海纳百川　自强不息　厚德笃学　知行合一
