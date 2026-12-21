# OceanBase 5.0.1 CE + OBProxy 极简部署（OpenEuler）

**安装包**：`oceanbase-all-in-one-5.0.1_20260730.el8.x86_64.tar.gz`  
**只部署**：`oceanbase-ce` + `obproxy-ce`（不上 grafana / prometheus / obagent）  
**业务入口**：仅 OBProxy **2883**（ODP digest 审计）  
**拓扑**：**只做单机**（一台库机上 Observer + OBProxy）。不做多机副本、不做主备集群。  
OBD 命令里虽有 `cluster` 字样，只是产品叫法——对你就是「这一套部署」；`servers` 里**只写一台**即可。  
真机改该机业务网 IP / 网卡 / 规格；纯本机自测才用 `127.0.0.1` + `devname: lo`。

查本机 IP 与网卡（写 `servers.ip` / `devname` 前先跑）：

```bash
# 推荐：一行看清网卡名、状态、IP（OpenEuler / 常见 Linux 都有）
ip -br a

# 更详细（官方文档也常用 ip addr）
ip addr

# 只要 IPv4 地址列表时
hostname -I
```

读 `ip -br a` 示例：`eth0 UP 10.10.10.1/24` → yaml 里 `ip: 10.10.10.1`、`devname: eth0`。  
`lo` 上的 `127.0.0.1` 仅本机可访问，生产给应用连时不要用。  
**`servers.ip` 必填**（官方必选），不配不会自动探测网卡，deploy 会失败；`devname` 在 4.2+ 可省略，OBD 会用该 IP 填 `local_ip`。

对照官方：[安装 obd（All in One）](https://www.oceanbase.com/docs/common-obd-cn-1000000007052752)、[单机部署](https://www.oceanbase.com/docs/community-obd-cn-1000000003146500)、[obproxy_digest.log](https://www.oceanbase.com/docs/common-odp-doc-cn-1000000005053662)、[ODP 配置项总览 V4.4.1](https://www.oceanbase.com/docs/common-odp-doc-cn-1000000006982650)。  

> **SELinux**：官方企业部署建议关闭 SELinux。本文**暂不配置** SELinux 目录策略；请保证数据目录对部署用户有 Unix 读写权限即可。若主机保持 Enforcing 且启动时报 Permission denied / AVC，再按官方关 SELinux，或另行做 `semanage fcontext`。

`#` 后面是说明，不要一并粘贴执行。下文示例用户 `lijian`、目录 `/opt/oceanbase` 请按现场替换。  
能直接改配置文件的（`nano`），不再用一串 `echo | tee`；命令行只保留必须执行的操作（安装、部署、校验等）。

## 目录

1. 一、解压并执行 install.sh
2. 查看已有部署
3. 二、主机初始化
4. 三、编写 ob.yaml（含审计留存 / ODP 自带轮转）
5. 四、部署并启动
6. 五、端口、开机自启与运维
7. 六、验收清单
8. 七、常见 OBD 报错 / 警告
9. 上机顺序

---

## 一、解压并执行 install.sh

假定安装包已在当前目录。官方离线安装：**不要** `rpm -ivh obd*.rpm`。

```bash
# 解压 all-in-one 包（-x 解压 -z gzip -f 指定文件名）
tar -xzf oceanbase-all-in-one-5.0.1_20260730.el8.x86_64.tar.gz

# 进入解压目录下的 bin（目录名以实际解压结果为准）
cd oceanbase-all-in-one-5.0.1_20260730.el8.x86_64/bin

# 官方安装脚本：安装 obd、OBClient，并把包内 RPM 导入本地镜像、关闭远程源
./install.sh

# 加载 OBD 环境变量（PATH 等），当前终端才能直接敲 obd / obclient
source ~/.oceanbase-all-in-one/bin/env.sh
```

无 sudo 时按提示回车后选 `n`，用当前用户安装。

上面的 `source` 只对当前终端有效。要以后新开终端自动生效，写进该用户的 `~/.bashrc`（root 就是 `/root/.bashrc`）。`install.sh` 有时已经追加过，先看一眼，避免重复两行：

```bash
grep oceanbase-all-in-one ~/.bashrc ~/.bash_profile 2>/dev/null
```

没有这一行再编辑：

```bash
nano ~/.bashrc
```

在文件末尾加上：

```text
source ~/.oceanbase-all-in-one/bin/env.sh
```

保存后重新登录，或在当前终端执行 `source ~/.bashrc`。SSH 登录若只读 `~/.bash_profile`、不读 `~/.bashrc`，把同一行也加到 `~/.bash_profile`。

```bash
# which：查可执行文件路径；都有输出且版本正常即安装成功
which obd
which obclient
obd --version
```

一般不必再执行 `obd repo add` / `obd mirror clone`（`install.sh` 已完成）。

---

## 查看已有部署

新开终端先加载环境，再查本机 OBD 登记过的集群。**已有部署就不要再 `deploy` 同名集群。**

```bash
source ~/.oceanbase-all-in-one/bin/env.sh

# 列出本机全部部署：名字、状态（running / stopped）、配置路径
obd cluster list
```

`list` 为空表示还没部署过。有名字（例如 `obprod`）时，把下面命令里的名字换成实际名称：

```bash
# 组件、状态、安装目录、端口（应看到 oceanbase-ce 与 obproxy-ce）
obd cluster display obprod

# 进程是否在
ps -ef | grep -E 'observer|obproxy' | grep -v grep

# 谁在听业务口 / 直连口
ss -tulnp | grep -E '2881|2883'
```

对照：

| 看到什么 | 含义 |
|---|---|
| `list` 无记录 | 未部署，从第二节继续 |
| `display` 里组件为 active，`2883` 在听 | 已在跑，不要重复 deploy |
| `list` 有名字但状态 stopped，进程没有 | 已部署未启动：`obd cluster start 名字` |
| 只有 `observer`、没有 `obproxy` | 缺代理，业务不要直连 2881；按现有部署补 OBProxy，不要整套重装 |

---

## 二、主机初始化（逐行执行）

单机启动时 OBD 会检查 **`fs.aio-max-nr ≥ 1048576`**、**`vm.max_map_count`**，以及 **nofile / stack**（不满足会打 WARN，见第七节）。  
数据目录示例为 `/opt/oceanbase`，部署账户示例为 `lijian`，按现场改。本文不处理 SELinux（见文首说明）。

### 1）系统参数

```bash
# 编辑内核参数
sudo nano /etc/sysctl.conf
```

在文件末尾增加下面两行后保存退出（`Ctrl+O` 回车，`Ctrl+X`）：

```text
fs.aio-max-nr = 1048576
vm.max_map_count = 655360
```

```bash
# 使 /etc/sysctl.conf 立即生效
sudo sysctl -p
```

```bash
# 先查现有 nofile，避免多处配置互相覆盖（limits.d 后加载，会盖掉 limits.conf）
grep -r nofile /etc/security/limits.conf /etc/security/limits.d/ 2>/dev/null
```

常见干扰项（发现就删掉或改成 655350）：

| 文件 | 常见旧值 | 处理 |
|---|---|---|
| `/etc/security/limits.d/90-ob.conf` | `655300`（旧脚本残留） | `sudo rm` 或改成 655350 |
| `/etc/security/limits.d/90-nofile.conf` | `20000`（系统/其它组件） | `sudo rm` 或改成 655350 |
| `/etc/security/limits.conf` 里重复的 `* … nofile 20000` | 与 655350 并存 | **删掉 20000 那两行**，只留一套 |

```bash
# 清理常见残留（按实际文件名执行；没有则跳过）
sudo rm -f /etc/security/limits.d/90-ob.conf
sudo rm -f /etc/security/limits.d/90-nofile.conf

# 编辑主配置（对齐 OBD 推荐值）
sudo nano /etc/security/limits.conf
```

在文件末尾保证**只有下面四行**（不要再保留 `20000` / `655300` 的 nofile）：

```text
* soft nofile 655350
* hard nofile 655350
* soft stack unlimited
* hard stack unlimited
```

保存后再确认全局无冲突：

```bash
grep -r nofile /etc/security/limits.conf /etc/security/limits.d/ 2>/dev/null
# 应只看到 655350，不应再有 20000 / 655300
```

> - OBD 推荐 open files 为 **655350**（不是 655300），否则报 `OBD-1007`。  
> - OBD 推荐 stack 为 **unlimited**，否则报 `OBD-1007`（Current value: 8192）。  
> - **`limits.d/*.conf` 会覆盖 `limits.conf`**：只改主文件、不删 `90-nofile.conf` 的 20000，会表现为「改了不生效」。  
> - limits 对**新登录会话**生效：改完必须退出 SSH 再登录（当前窗口 `ulimit` 仍是旧值；一般不必 reboot）。

### 2）数据目录权限

```bash
# 只建父目录即可；home_path 由 OBD 在空目录下初始化
# 若事先 mkdir 了 observer/obproxy 且里面已有文件，deploy 会报 OBD-1002（目录非空）
sudo mkdir -p /opt/oceanbase

# 把目录交给部署账户（把 lijian 换成实际用户）
sudo chown -R lijian:lijian /opt/oceanbase

# 属主可读写执行，同组可读执行，其他人无权限
sudo chmod 750 /opt/oceanbase

# 确认属主与权限
ls -ld /opt/oceanbase
```

### 3）防火墙（firewalld，可选）

防火墙管的是**别的机器能不能连进来**。本机自己连 `127.0.0.1:2883` 不用放行。业务机要远程连 OBProxy 时，才放行 **2883**。Observer 的 2881、2882 只给本机，不要对外开放。

放行、关闭都要带 `--permanent`，然后 `--reload` 才写入配置并立即生效。

```bash
# 防火墙是否在跑
sudo systemctl status firewalld

# 查看已经放行的端口
sudo firewall-cmd --list-ports

# 持久放行 OBProxy 业务口
sudo firewall-cmd --permanent --add-port=2883/tcp
sudo firewall-cmd --reload

# 再看一眼，列表里应有 2883/tcp
sudo firewall-cmd --list-ports
```

关闭已经放行的端口（例如误开了 2881，或不再对外提供 2883）：

```bash
sudo firewall-cmd --permanent --remove-port=2881/tcp
sudo firewall-cmd --reload
sudo firewall-cmd --list-ports
```

`firewalld` 未安装或未启动时，这几条会失败，本机访问不受影响，可跳过。

### 4）用部署账户重新登录后校验

```bash
# 确认当前用户
id -un

# 确认对该目录有写权限
touch /opt/oceanbase/.write_test && rm /opt/oceanbase/.write_test

# 预期 655350（OBD 推荐）
ulimit -n

# 预期 unlimited（OBD 推荐；若显示 8192 说明 limits 未生效，需重新登录）
ulimit -s

# 预期 1048576、655360
sysctl fs.aio-max-nr vm.max_map_count

# 再看一眼属主
ls -ld /opt/oceanbase
```

---

## 三、编写 ob.yaml（生产单机 · 吃满硬件 · 全量 SQL 留 N 天）

目标：独立库机、**单机** CE + OBProxy；业务只连 **2883**；全量 SQL 进 digest；超 **N** 天删归档（ODP **自带**轮转/清理，**不要**再对 `obproxy*.log` 挂 Linux logrotate，通识见 [logrotate日志轮转文档.md](logrotate日志轮转文档.md)）。

生产资源口诀：内存 ≥16G 才开 `production_mode`；日志盘 ≥ `memory_limit×3`；数据与 redo **分盘**；[单机官方示例](https://www.oceanbase.com/docs/community-obd-cn-1000000003146500) 的 6G **不能当生产抄**。

### 3.1 实施前先算

```bash
free -g && nproc && df -h
# IP / 网卡命令见文首
```

| 要填 | 怎么定 |
|------|--------|
| `servers.ip` / `devname` | 文首 `ip -br a`；IP 必填，不要 `/24` |
| 内存 / CPU | `memory_limit` 可写绝对值，或 `0` + `memory_limit_percentage: 85～90`；`cpu_count: 0` 自动；`system_memory` 可 `0` 自适应 |
| `log_disk_size` / `datafile_*` | 分盘手写更稳；`log_disk_size ≥ memory_limit×3` |
| 审计 N 天 | `max_syslog_file_time`；`log_dir_size_threshold ≥ 日增量×N×1.3`（上线后 `du` 再核） |

### 3.2 生产模板

端口默认 **2881 / 2882 / 2883**。下面以「约 64G 内存、分盘、审计 30 天」为参考——**按现场重算，禁止小规格照抄**。保存为 `./ob.yaml`：

```yaml
# =============================================================================
# 生产单机 · oceanbase-ce + obproxy-ce
# 部署前：改【必改】；按 3.1 公式核算内存/磁盘/N；密码务必更换
# obd cluster deploy <名> -c ./ob.yaml
# =============================================================================

oceanbase-ce:
  servers:
    # 【必改·仅一台】业务网 IP（文首查询）；应用连该 IP:2883。自测才用 127.0.0.1
    - ip: 10.10.10.1
  global:
    # 【必改】对应网卡名；仅 127.0.0.1 时用 lo。4.2+ 也可省略，OBD 用 servers.ip 填 local_ip
    devname: eth0
    home_path: /opt/oceanbase/observer  # 【必改】空目录；与 OBProxy 分开。非空 → OBD-1002
    # 【强烈建议】数据 / clog 分盘；同盘仅 WARN OBD-1012。路径写错比不配更危险
    data_dir: /data/ob
    redo_dir: /redo/ob
    mysql_port: 2881                    # 运维直连；业务禁止（无 digest）
    rpc_port: 2882
    obshell_port: 2886

    memory_limit: 56G                   # 或 0 + memory_limit_percentage（见 3.1）
    # memory_limit_percentage: 85
    system_memory: 6G                   # 或 0 自适应
    production_mode: true               # ≥16G 才 true
    cpu_count: 0                        # 0=自动探测
    scenario: oltp
    enable_auto_start: true             # 只拉 Observer；代理见第五节 systemd。obd≥3.2；需 sudo；非容器

    datafile_size: 200G
    datafile_next: 20G
    datafile_maxsize: 2T
    log_disk_size: 168G                 # ≥ memory_limit×3

    root_password: "ChangeMe_Root_Strong!"
    zone: zone1                         # 单机占位，勿为「多机」去改
    cluster_id: 1

obproxy-ce:
  depends:
    - oceanbase-ce
  servers:
    - ip: 10.10.10.1                    # 同机与 Observer 相同
  global:
    home_path: /opt/oceanbase/obproxy
    listen_port: 2883                   # 业务唯一入口

    # —— 全量审计 + ODP 自带轮转/按 N 天清理（勿再挂 logrotate；勿写 enable_sql_audit）——
    query_digest_time_threshold: 0s     # 0s=全量（默认 100ms）
    digest_sql_length: 65536            # 默认仅 1024 会截断
    syslog_io_bandwidth_limit: 200MB    # 默认约 30MB/s，全量易限流丢日志
    enable_syslog_file_compress: true   # 按天清理依赖此项 true
    max_syslog_file_time: 30d           # 【改 N】超龄删归档
    max_syslog_file_count: 0            # 0=只按天
    max_log_file_size: 512M
    log_dir_size_threshold: 500G        # ≥ 日增量×N×1.3，过小会提前清
    log_file_percentage: 80

    skip_proxy_sys_private_check: true
    enable_strict_kernel_release: false
```

未分盘时注释掉错误的 `data_dir`/`redo_dir`（接受 OBD-1012），有盘再配。

---

## 四、部署并启动

`obd cluster deploy` 后面的名字（下文用 `obprod`）只是**本机部署别名**，方便以后 `start` / `stop` / `display` 引用；**不是**「demo 演示模式」。  
真正装哪些组件，完全由 `ob.yaml` 决定——本文只有 `oceanbase-ce` 与 `obproxy-ce`。

用**部署账户**执行（先确认已重新登录，`ulimit -n` / `ulimit -s` 已是 655350 / unlimited）：

```bash
# 当前 shell 未加载过环境时，先 source
source ~/.oceanbase-all-in-one/bin/env.sh

# 按 ob.yaml 把组件装到 home_path（只装 yaml 里写的 CE + OBProxy）
obd cluster deploy obprod -c ./ob.yaml

# 启动名为 obprod 的部署
obd cluster start obprod

# 查看各组件状态是否正常
obd cluster display obprod
```

**`home_path` 非空（OBD-1002）**：OBD 拒绝部署以免误删数据。

```bash
# 先看目录里有什么
ls -la /opt/oceanbase/observer /opt/oceanbase/obproxy

# 确认是失败残留、可清空后再强制部署（生产慎用；-f 会清空 home_path）
obd cluster deploy obprod -c ./ob.yaml -f
```

**常见 WARN**：见第七节。仅有 WARN、无 ERROR 时可继续 `start`。

```bash
# 业务连 2883（才有 digest）；把 IP/密码换成现场
obclient -h127.0.0.1 -P2883 -uroot@sys -p'ChangeMe_Root_Strong!' -e "SELECT 1"

# 核对审计相关 proxyconfig（项已在第三节 yaml；热改用 ALTER proxyconfig）
obclient -h127.0.0.1 -P2883 -uroot@proxysys -e "SHOW proxyconfig LIKE '%digest%';"
ls -lh /opt/oceanbase/obproxy/log/obproxy_digest.log*
grep -F 'REACH SYSLOG RATE LIMIT' /opt/oceanbase/obproxy/log/obproxy.log | tail
```

---

## 五、端口、开机自启与运维

| 用途 | 端口 | 范围 |
|---|---|---|
| 业务（审计） | **2883** | 应用可达 |
| Observer SQL | 2881 | 本机运维 |
| Observer RPC | 2882 | 本机 / 节点间 |

```bash
# 查看组件状态
obd cluster display obprod

# 停止（多数 OBD 版本 stop 无 -f；卡住见下方「强制卸载」）
obd cluster stop obprod

# 再启动
obd cluster start obprod
```

### 开机自启

官方：[设置开机自启动](https://www.oceanbase.com/docs/common-oceanbase-database-standalone-1000000006076868)（obd ≥ 3.2）。

**Observer**：第三节 `ob.yaml` 里已写 `enable_auto_start: true` 且按该文件 `deploy` 过 → **本步可跳过**（首次部署即生效）。  
仅当当时没配、事后要补开时：

```bash
obd cluster edit-config obprod
# 常打开 vim：i 编辑，Esc，:wq 保存退出（见 [vim常用命令.md](vim常用命令.md)）
# 在 oceanbase-ce.global 加 enable_auto_start: true 后按提示执行，常见为：
obd cluster reload obprod
```

**OBProxy**：**无**对等 yaml 项，仍须配 systemd（通识见 [systemctl文档.md](systemctl文档.md)）。用户 / 部署名按现场改：

```bash
sudo nano /etc/systemd/system/obd-obproxy-obprod.service
```

```ini
[Unit]
Description=Start obproxy-ce (obprod) via OBD
After=network-online.target
Wants=network-online.target

[Service]
Type=oneshot
RemainAfterExit=yes
User=lijian
Environment=HOME=/home/lijian
ExecStart=/bin/bash -lc 'source ~/.oceanbase-all-in-one/bin/env.sh && obd cluster start obprod -c obproxy-ce'
ExecStop=/bin/bash -lc 'source ~/.oceanbase-all-in-one/bin/env.sh && obd cluster stop obprod -c obproxy-ce'

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now obd-obproxy-obprod.service
systemctl is-enabled obd-obproxy-obprod.service
```

### 正常卸载重装（有数据会丢）

**stop → destroy → deploy**，不要跳过 stop 直接清目录。

```bash
obd cluster stop obprod
obd cluster destroy obprod -f
obd cluster deploy obprod -c ./ob.yaml
obd cluster start obprod
```

### 强制卸载（stop 卡住 / destroy 失败 Stop obshell）

`stop` 通常无 `-f`。Ctrl+C 后：

```bash
ps -ef | grep -E 'observer|obproxy|obshell' | grep -v grep
pkill -9 observer 2>/dev/null || true
pkill -9 obproxy 2>/dev/null || true
pkill -9 obshell 2>/dev/null || true
obd cluster destroy obprod -f
rm -rf /opt/oceanbase/observer /opt/oceanbase/obproxy   # 路径按 yaml；确认可删
sudo mkdir -p /opt/oceanbase && sudo chown -R "$(whoami):$(whoami)" /opt/oceanbase
ulimit -n && ulimit -s    # 655350 / unlimited
obd cluster deploy obprod -c ./ob.yaml && obd cluster start obprod
```

---

## 六、验收清单

1. `ulimit -n` = 655350，`ulimit -s` = unlimited  
2. `obd cluster display obprod`：仅 CE + OBProxy，状态正常  
3. 业务只连 **2883**；digest 全量、SQL 长度、N 天清理与第三节 yaml 一致  
4. `obproxy_digest.log` 有记录；无持续 `REACH SYSLOG RATE LIMIT`  
5. 未对业务网开放 2881 / 2882  
6. Observer `enable_auto_start` + OBProxy systemd 均为开机自启；重启后两边都正常  

---

## 七、常见 OBD 报错 / 警告

| 编号 | 级别 | 含义 | 处理 |
|---|---|---|---|
| OBD-1002 | ERROR | `home_path` 非空 | 清空目录，或确认可删后 `deploy ... -f` |
| OBD-1007 | WARN | open files 不是 655350 | 设 `nofile 655350`，并清掉 `limits.d` / 重复的 20000、655300，重新登录 |
| OBD-1007 | WARN | stack 不是 unlimited | 设 `stack unlimited`，重新登录 |
| （本地） | — | `ulimit -n` 仍是 20000/655300 | 查 `grep -r nofile …`；`limits.d` 后加载会覆盖主文件 |
| OBD-1012 | WARN | clog 与 data 在同一块盘 | 单盘可忽略；有盘则配 `data_dir` / `redo_dir` |
| OBD-1027 | 提示 | 配合 1002，可用 `-f` 强制部署 | 仅在确认目录可清空时使用 |
| （本地） | — | `stop` 卡在 Connect to observer | `stop` 无 `-f`：Ctrl+C → `pkill` → `destroy -f` |
| （本地） | — | destroy 失败于 Stop obshell | `pkill -9 obshell` 后再 `destroy -f` |

---

## 上机顺序

1. 一：`tar` → `install.sh` → `source env.sh`  
2. 查看已有部署；已在跑则不要再 deploy  
3. 二：sysctl + limits → 建目录 → 重新登录校验 ulimit  
4. 三：写 `ob.yaml` → 四：`deploy` / `start` → 连 2883、核对 digest  
5. 五：OBProxy systemd 自启 → 六：验收  
6. 重装：五里 **stop → destroy**；异常走强制卸载
