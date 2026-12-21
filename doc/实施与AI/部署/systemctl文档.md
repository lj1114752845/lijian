# systemctl / systemd 入门

> 面向：在 Linux 上部署护理后台、Caddy、frp 等、需要**开机自启与常驻进程**的实施同学  
> 相关：护理 jar / Caddy 完整步骤见 [部署文档.md](部署文档.md)；frp 见 [frp部署.md](frp部署.md)

**systemd**：多数现代 Linux（Alibaba Cloud Linux、Rocky、Ubuntu 等）的**服务管理器**，负责开机启动、进程监护、日志收集。  
**systemctl**：操作 systemd 的命令行工具（启停、开机自启、看状态）。  
**单元（unit）**：一份配置文件，常见是 `*.service`（跑一个程序）。

手写 `nohup java -jar … &` 关机即丢、崩溃不拉起；正式环境应做成 systemd 服务。

---

## 1. 配置文件放哪


| 路径                                                  | 用途                           |
| --------------------------------------------------- | ---------------------------- |
| `/etc/systemd/system/*.service`                     | **自己写的服务**（护理、Caddy、frp…）放这里 |
| `/usr/lib/systemd/system/` 或 `/lib/systemd/system/` | 系统/软件包自带的单元，**少直接改**         |
| `/etc/systemd/system/某服务.service.d/*.conf`          | **覆盖片段**（drop-in），不改原文件也能改参数 |


编辑自建服务：

```bash
sudo nano /etc/systemd/system/nursing.service
```

**改完** `.service` **或 drop-in 后必须**：

```bash
sudo systemctl daemon-reload
```

否则 systemd 仍用旧配置。

---



## 2. 常用命令

下文以服务名 `nursing` 为例；换 Caddy / frp 时把名字改成 `caddy`、`frps`、`frpc` 即可。

### 2.1 启停与重启


| 命令                                   | 作用                                         |
| ------------------------------------ | ------------------------------------------ |
| `sudo systemctl start nursing`       | 启动                                         |
| `sudo systemctl stop nursing`        | 停止                                         |
| `sudo systemctl restart nursing`     | 先停再启（换 jar、改 Spring 配置后常用）                 |
| `sudo systemctl reload nursing`      | **热加载**（仅服务声明了 `ExecReload=` 时有效；Caddy 常用） |
| `sudo systemctl try-restart nursing` | 仅在已运行时才重启                                  |




### 2.2 开机自启


| 命令                                     | 作用                             |
| -------------------------------------- | ------------------------------ |
| `sudo systemctl enable nursing`        | 登记开机自启（不一定立刻启动）                |
| `sudo systemctl disable nursing`       | 取消开机自启                         |
| `sudo systemctl enable --now nursing`  | 开机自启 **并立刻启动**（新建服务最常用）        |
| `sudo systemctl disable --now nursing` | 取消自启 **并立刻停止**                 |
| `systemctl is-enabled nursing`         | 是否开机自启（`enabled` / `disabled`） |


`enable` 会在 `multi-user.target.wants/` 下建软链，指向你的 `.service` 文件。

### 2.3 删除已配置的服务

`disable` **只取消开机自启**，单元文件还在，随时还能 `start`。要**彻底拿掉**自建服务，按下面做（以 `nursing` 为例，换成 `caddy` / `obd-obproxy-obprod` 等即可）。

```bash
# 1）停掉并取消开机自启（没有在跑、未 enable 也可执行，报错可忽略）
sudo systemctl disable --now nursing

# 2）确认单元文件与覆盖片段路径（自建一般在 /etc/systemd/system/）
systemctl cat nursing
systemctl show nursing -p FragmentPath -p DropInPaths

# 3）删主配置；若有 drop-in 目录一并删
sudo rm -f /etc/systemd/system/nursing.service
sudo rm -rf /etc/systemd/system/nursing.service.d

# 4）让 systemd 忘掉已删单元；清掉 failed 残留（可选）
sudo systemctl daemon-reload
sudo systemctl reset-failed nursing 2>/dev/null || true

# 5）验收：不应再列出该单元；status 为 not-found / 无 unit
systemctl list-unit-files --type=service | grep nursing || true
systemctl status nursing --no-pager
```

注意：

| 点 | 说明 |
|----|------|
| 只删文件、不 `disable` / 不 `daemon-reload` | 软链或缓存可能残留，重启后行为怪异 |
| `/usr/lib/systemd/system/` 里包自带的单元 | **不要**随便 `rm`；用 `disable` 即可，或 `dnf`/`yum`/`apt` 卸包 |
| `mask` | 比 `disable` 更狠（禁止任何启动）；一般删除自建服务**不必** `mask`，删文件即可 |
| 业务数据 / jar / 日志目录 | systemd 删单元**不会**自动删 `/opt/nursing` 等；数据要另清 |

### 2.4 状态与排查


| 命令                                                        | 作用                                  |
| --------------------------------------------------------- | ----------------------------------- |
| `systemctl status nursing --no-pager`                     | 是否在跑、最近几行日志、退出码                     |
| `systemctl is-active nursing`                             | 一行：`active` / `inactive` / `failed` |
| `systemctl list-units --type=service --state=running`     | 当前在跑的服务                             |
| `systemctl list-unit-files --type=service \| grep nursing` | 本机是否登记过该服务                          |
| `systemctl cat nursing`                                   | 打印实际生效的单元内容（含 drop-in）              |
| `systemctl show nursing -p FragmentPath -p DropInPaths`   | 主文件与覆盖片段路径                          |


期望正常时：`status` 里为 `Active: active (running)`。

### 2.5 日志（journalctl）

服务标准输出 / 标准错误默认进 **journal**（与业务自己写的 `logs/` 文件是两套）：


| 命令                                           | 作用              |
| -------------------------------------------- | --------------- |
| `journalctl -u nursing -n 50 --no-pager`     | 最近 50 行         |
| `journalctl -u nursing -f`                   | 持续跟踪（Ctrl+C 退出） |
| `journalctl -u nursing --since "1 hour ago"` | 最近一小时           |
| `journalctl -u nursing --since today`        | 今天              |
| `journalctl -u nursing -p err -n 100`        | 只看错误级           |


护理业务文件日志仍在 `WorkingDirectory` 下的 `logs/`（见应用配置）；**起不来、systemd 报错**时先看 `journalctl -u …`。

---



## 3. `.service` 配置文件怎么写

最小结构三节：`[Unit]`（依赖与说明）、`[Service]`（怎么跑）、`[Install]`（挂到哪一级开机目标）。

### 3.1 字段说明（常用）

`[Unit]`


| 字段                     | 含义                                                   |
| ---------------------- | ---------------------------------------------------- |
| `Description=`         | 说明文字，`status` 里能看到                                   |
| `After=`               | **顺序**：等这些单元之后再启（如 `network.target`）。**不等于**「对方必须成功」 |
| `Requires=` / `Wants=` | 强依赖 / 弱依赖；新手多用 `After=network.target` 即可             |


`[Service]`


| 字段                   | 含义                                                           |
| -------------------- | ------------------------------------------------------------ |
| `Type=`              | 默认 `simple`：`ExecStart` 即主进程。fork 类守护进程才用 `forking`          |
| `User=` / `Group=`   | 以何用户跑（须能读程序、写日志与数据目录）                                        |
| `WorkingDirectory=`  | 工作目录；相对路径（如 `his-lib/`、`logs/`）都相对这里                         |
| `ExecStart=`         | **启动命令**；systemd **不读** `~/.bashrc`，java 等须写**绝对路径**         |
| `ExecReload=`        | `systemctl reload` 时执行的命令（可选）                                |
| `Restart=`           | `no` / `on-failure` / `always` 等；生产常 `on-failure` 或 `always` |
| `RestartSec=`        | 重启间隔秒数（可选，默认约 100ms 级）                                       |
| `SuccessExitStatus=` | 哪些退出码算正常停（Spring Boot 收 SIGTERM 常见 **143**）                  |
| `Environment=`       | 环境变量，可写多行                                                    |
| `EnvironmentFile=`   | 从文件加载环境变量（如 `/etc/nursing/env`）                              |
| `LimitNOFILE=`       | 打开文件数上限（连接多、OceanBase 相关进程常要调大）                              |


`[Install]`


| 字段                           | 含义                    |
| ---------------------------- | --------------------- |
| `WantedBy=multi-user.target` | 多用户文本/服务器模式开机时拉起（最常见） |




### 3.2 完整示例：护理 jar

路径按现场改；与 [部署文档.md](部署文档.md) 第五节一致。

```ini
[Unit]
Description=nursing
After=network.target

[Service]
User=lijian
WorkingDirectory=/opt/nursing
# java、jar 都用绝对路径；此处为单元写法示例，机器最低 16G（堆 10g）。生产请把 部署文档.md §5.1 的完整 JVM 参数（堆/元空间/堆外/GC 日志/OOM/时区/编码）一并写入 ExecStart，-Xms/-Xmx 两者设成一样
ExecStart=/usr/lib/jdk/jdk-25.0.1+9/bin/java -Xms10g -Xmx10g -XX:MaxMetaspaceSize=880m -jar /opt/nursing/nursing-1.0.0-beta.jar
SuccessExitStatus=143
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

保存后：

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now nursing
sudo systemctl status nursing --no-pager
```



### 3.3 示例：需要热加载时（Caddy 思路）

```ini
[Service]
ExecStart=/usr/bin/caddy run --config /etc/caddy/Caddyfile
ExecReload=/usr/bin/caddy reload --config /etc/caddy/Caddyfile
Restart=on-failure
```

改配置：先校验，再 `reload`（不必整进程 `restart`）：

```bash
caddy validate --config /etc/caddy/Caddyfile && sudo systemctl reload caddy
```



### 3.4 用 drop-in 改参数（不改原文件）

```bash
sudo systemctl edit nursing
```

会生成类似 `/etc/systemd/system/nursing.service.d/override.conf`，例如：

```ini
[Service]
# 覆盖或追加环境变量
Environment=SPRING_PROFILES_ACTIVE=mysql
```

**例：只改 JVM 内存**。`ExecStart` 是单值项，drop-in 里必须**先用空值清空、再写完整新命令**（只写一行新的会报「more than one ExecStart」）。注意 drop-in 覆盖的是**整条** `ExecStart`，所以 GC 日志、OOM 处理、时区等固定参数必须一并写全，否则覆盖后会全部丢失——下例除内存值外与 [部署文档.md](部署文档.md) §5.1 的完整命令一致：

```ini
[Service]
ExecStart=
ExecStart=/usr/lib/jdk/jdk-25.0.1+9/bin/java -Xms10g -Xmx10g -XX:MaxMetaspaceSize=880m -XX:MaxDirectMemorySize=440m -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/opt/nursing/logs -XX:+ExitOnOutOfMemoryError -Xlog:gc*:file=/opt/nursing/logs/gc.log:time,uptime,level,tags:filecount=5,filesize=20m -Duser.timezone=Asia/Shanghai -Dfile.encoding=UTF-8 -jar /opt/nursing/nursing-1.0.0-beta.jar
```

内存取值算法（按机器总内存换算）与验证方法见 [部署文档.md](部署文档.md) §5.1。

然后：

```bash
sudo systemctl daemon-reload
sudo systemctl restart nursing
```

查看最终合并结果：`systemctl cat nursing`。

---



## 4. 从「新建服务」到「日常运维」清单


| 步骤          | 命令 / 动作                                          |
| ----------- | ------------------------------------------------ |
| 1. 写单元      | `sudo nano /etc/systemd/system/名字.service`       |
| 2. 重载配置     | `sudo systemctl daemon-reload`                   |
| 3. 开机并启动    | `sudo systemctl enable --now 名字`                 |
| 4. 看是否成功    | `systemctl status 名字 --no-pager`                 |
| 5. 看日志      | `journalctl -u 名字 -n 80 --no-pager`              |
| 6. 以后改配置/换包 | 改文件 →（若改了 `.service`）`daemon-reload` → `restart` |
| 7. 临时停服     | `sudo systemctl stop 名字`                         |
| 8. 下线且不再自启  | `sudo systemctl disable --now 名字`                |
| 9. **彻底删除**单元 | 见 **2.3**：`disable --now` → 删 `.service`（及 `.d`）→ `daemon-reload` |

---



## 5. 定时任务：`.timer`（可选）

除了 cron，也可用 systemd **定时器**触发一次性任务（例如每天备份）。常见是一对文件：

- `ob-backup.service`：`Type=oneshot`，真正执行备份命令  
- `ob-backup.timer`：`OnCalendar=*-*-* 04:00:00`，到点启动上面的 service

```bash
sudo systemctl enable --now ob-backup.timer
systemctl list-timers --all
```

常驻「自己内部调度」的 Agent，一般只需要一个长期 `Type=simple` 的 `.service` 开机自启，不必再为每个任务写 timer。

---



## 6. 常见坑


| 现象                             | 原因与处理                                                    |
| ------------------------------ | -------------------------------------------------------- |
| `status` 里 `activating` / 一直失败 | 看 `journalctl -u …`；常见是路径错、权限不足、端口占用                     |
| `ExecStart` 里写了 `java` 却找不到    | systemd 无登录环境；改成 **java 绝对路径**                           |
| 改了 `.service` 不生效              | 忘了 `daemon-reload`，或改完未 `restart`                        |
| `WorkingDirectory` 不对          | 相对路径的 `his-lib`、上传目录找不到；必须与部署目录一致                        |
| `enable` 了但重启机没有               | 查 `is-enabled`；确认 `[Install] WantedBy=multi-user.target` |
| 用 root 跑业务                     | 能跑但不安全；生产用专用 `User=`，并 `chown` 数据目录                      |
| `reload` 没反应                   | 单元没有 `ExecReload=`，应改用 `restart`                         |
| SELinux 拒跑二进制                  | 见部署文档 JDK/Caddy 相关；`restorecon` 或按现场策略处理                 |


端口是否在听（护理默认 8080）：

```bash
ss -lntp | grep ':8080 '
```

---



## 7. 和本仓库其它文档的关系


| 文档                               | 内容                                               |
| -------------------------------- | ------------------------------------------------ |
| [部署文档.md](部署文档.md)               | 护理 `nursing.service`、Caddy `caddy.service` 的现场步骤 |
| [frp部署.md](frp部署.md)             | `frps.service` / `frpc.service`                  |
| [linux部署常用命令.md](linux部署常用命令.md) | 精简命令速查（含一小段 systemd）                             |
| 本文                               | systemctl / 单元文件 / journalctl **通用说明**           |


实施时：**先按本文理解命令与配置结构，再按具体组件文档抄对应的** `.service` **内容。**