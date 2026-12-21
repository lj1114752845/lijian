# Linux 日志轮转（logrotate）

> 面向：应用机 / 库机实施同学  
> 相关：[部署文档.md](部署文档.md)、[systemctl文档.md](systemctl文档.md)  
> OBProxy / ODP **自带**日志轮转（配置在 [OceanBase 文档](OceanBase%205.0.1%20CE%20+%20OBProxy%20生产部署文档.md) 第三节 `ob.yaml`）——**不要**再对 `obproxy*.log` 挂本页规则

Linux 自带的 **logrotate** 按配置定时切割、压缩、删除日志文件，避免 `/var/log` 等目录把盘撑满。多数发行版已装好，并由 **cron / systemd timer** 每天跑一次。

本文讲系统侧 logrotate；**不是**护理 jar 里 Logback 的按天滚动（那是应用自己切 `logs/nursing-error.*.log`）。

---

## 1. 是什么、谁在跑

| 概念 | 说明 |
|------|------|
| `logrotate` | 按规则轮转指定路径的日志文件 |
| `/etc/logrotate.conf` | 全局默认（含 `include /etc/logrotate.d`） |
| `/etc/logrotate.d/*` | **各服务自己的规则**（推荐只改这里） |
| 触发方式 | 常见为每日 cron（如 `/etc/cron.daily/logrotate`）或 `logrotate.timer` |

查看是否已安装、最近是否跑过：

```bash
# 有版本输出即已安装
logrotate --version

# 部分系统有状态文件（路径因发行版而异）
ls -l /var/lib/logrotate/status 2>/dev/null || ls -l /var/lib/logrotate.status 2>/dev/null
```

手动干跑（**不真正改文件**，只打印会做什么）：

```bash
sudo logrotate -d /etc/logrotate.d/你的规则文件
```

强制按配置执行一轮（慎用，会立刻切文件）：

```bash
sudo logrotate -f /etc/logrotate.d/你的规则文件
```

---

## 2. 配置放哪

```bash
# 看全局默认（少改）
sudo less /etc/logrotate.conf

# 列出现有规则（rsyslog、yum、nginx…）
ls /etc/logrotate.d/

# 新建护理相关规则（示例文件名）
sudo nano /etc/logrotate.d/nursing
```

改完一般**不用** `daemon-reload`；等次日定时任务执行，或用上面的 `-d` / `-f` 验证。

权限：规则文件建议 `root:root`、`0644`。

---

## 3. 常用指令（写在花括号里）

一份规则大致形状：

```text
/path/to/app.log {
    daily
    rotate 30
    missingok
    notifempty
    compress
    delaycompress
    copytruncate
    dateext
}
```

| 指令 | 含义 |
|------|------|
| `daily` / `weekly` / `monthly` | 按天 / 周 / 月轮转（还须达到 size 条件时另见 `size`） |
| `size 100M` | 超过该大小才切（可与时间条件组合，视版本语义） |
| `rotate N` | 保留约 N 份历史，更早的删掉 |
| `missingok` | 文件不存在不报错 |
| `notifempty` | 空文件不轮转 |
| `compress` | 旧文件 gzip（`.gz`） |
| `delaycompress` | 最近一份历史先不压，方便还在读的工具 |
| `dateext` | 历史名带日期（如 `app.log-20261028`），而不是 `.1` `.2` |
| `copytruncate` | **先复制再清空原文件**；进程仍往原 inode 写时常用，**不必重启进程** |
| `create 0640 user group` | 轮转后按权限新建空日志（与 `copytruncate` 二选一时要看场景） |
| `postrotate` … `endscript` | 切完后执行命令（如 `systemctl reload rsyslog`） |

**`copytruncate` vs 重启/发信号**：  
进程一直打开同一个文件句柄时，若用「改名 + 新建」而不通知进程，日志会继续写到已改名的旧文件。`copytruncate` 适合**不能/不想重启**的服务；代价是有极短窗口可能丢几行。rsyslog 等支持信号的，更常用 `postrotate` 里 `reload`。

---

## 4. 现场示例

### 4.1 系统日志（一般已有，勿重复建）

发行版通常已为 `/var/log/messages`、`/var/log/secure` 等配好规则（在 `rsyslog` / `syslog` 相关文件里）。先看再改：

```bash
ls /etc/logrotate.d/
sudo less /etc/logrotate.d/rsyslog   # 或 syslog
```

只调 `rotate`（保留份数）即可，避免复制一整份冲突规则。

### 4.2 护理应用目录里「自己写的、且不会自切」的日志

护理 jar 的 `logs/nursing.log` / `nursing-error.log` / `nursing-care-rule-fail.log` **已由 Logback 按天+100MB 切、保留 30 天**（`logback-spring.xml` SizeAndTimeBased，root=WARN、`com.ljq.nursing`=INFO），**不要**再对同一文件配 logrotate（会抢文件、重复压缩）。

若现场另有**追加写、不会自切**的文本日志（自研脚本、旁路组件），可参考：

```bash
sudo nano /etc/logrotate.d/nursing-extra
```

```text
/opt/nursing/logs/extra-app.log {
    daily
    rotate 30
    missingok
    notifempty
    compress
    delaycompress
    dateext
    copytruncate
}
```

```bash
sudo logrotate -d /etc/logrotate.d/nursing-extra
```

路径按现场改；多文件可写多行路径。**注意**：不要用 `/opt/nursing/logs/*.log` 通配——它会连 Logback 自管的 `nursing.log`/`nursing-error.log`/`nursing-care-rule-fail.log` 一起轮转，造成抢文件。只列**非 Logback 管理**的旁路日志文件。

（通配时务必排除已被 Logback 管理的 `nursing-error*`、`nursing-care-rule-fail*`，或只点名需要切的文件。）

### 4.3 OBProxy / ODP（不要用 logrotate）

ODP 用 `max_log_file_size`、`log_dir_size_threshold` 等**进程内**切分与清理（含 `obproxy_digest.log` 所在目录）。  
默认**不要**再写 `/etc/logrotate.d/obproxy-*`。查看与调参见 OceanBase 部署文档第三节 `ob.yaml`（ODP 自带项）。

---

## 5. 与 journald 的区别（别混）

| | **logrotate** | **journald** |
|--|---------------|--------------|
| 管什么 | 磁盘上的**文本/日志文件** | systemd 收集的**二进制 journal**（含 `nursing` 服务 stdout） |
| 配置 | `/etc/logrotate.d/…` | `/etc/systemd/journald.conf` |
| 查看 | `less` / `tail` 文件 | `journalctl -u nursing` |

护理服务 INFO 多半在 journal 里。限制 journal 占盘示例（系统级，改完重启 journald）：

```bash
sudo nano /etc/systemd/journald.conf
```

```ini
[Journal]
SystemMaxUse=500M
MaxRetentionSec=30day
```

```bash
sudo systemctl restart systemd-journald
```

这与 logrotate **不是同一套机制**。

---

## 6. 检查清单

| 项 | 说明 |
|----|------|
| 规则放在 `/etc/logrotate.d/`，一个服务一个文件 | 便于维护 |
| `-d` 干跑无报错再依赖每日任务 | 先验证 |
| 已对 Logback 自切的护理 error/规则失败文件 | **不要**再挂 logrotate |
| OBProxy / ODP 日志（含 digest） | **不要**再挂 logrotate，用 proxyconfig |
| 进程不 reload、又一直写同一文件 | 优先考虑 `copytruncate` |
| 需要保留多久 | 用 `rotate N`（配合 `daily` 约等于 N 天） |
| 护理控制台 INFO | 用 `journalctl` + journald 配额，不是 logrotate |

---

## 7. 常用命令速查

```bash
logrotate --version
ls /etc/logrotate.d/
sudo nano /etc/logrotate.d/某服务
sudo logrotate -d /etc/logrotate.d/某服务    # 干跑
sudo logrotate -f /etc/logrotate.d/某服务    # 强制执行一轮
# 看全局是否 include 了 d 目录
grep -n include /etc/logrotate.conf
```
