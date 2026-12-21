### 第一阶段：清理旧进程（非常重要）

如果你之前用 `nohup` 或 `screen` 等方式在后台运行过 frp，**必须先清理掉**，否则会与 Systemd 服务抢占端口。

# 1. 查找并杀死残留的 frps 和 frpc 进程
pkill -9 frps
pkill -9 frpc

# 2. 检查端口是否已释放（假设服务端监听 7000 端口，如果没有输出说明已释放）
netstat -tlnp | grep 7000

---

### 第二阶段：服务端配置 (公网服务器)

假设 frp 解压路径为 `/root/frp/`。

**1. 编辑** `frps.toml`

```toml
# ================= 基础配置 =================
# 服务端监听端口，客户端需要通过这个端口连接
bindPort = 7000

# ================= 鉴权配置 =================
# 强烈建议设置，防止他人恶意使用
auth.method = "token"
# 设置你的连接密码，客户端必须填写一致的 token
auth.token = "your_secure_password_here"

# ================= 仪表盘配置 (可选) =================
webServer.addr = "0.0.0.0"
webServer.port = 7500
webServer.user = "admin"
webServer.password = "admin_password"

# ================= 日志配置 =================
# 配合 Systemd 的 WorkingDirectory，日志会生成在 /root/frp/frps.log
log.to = "./frps.log"
log.level = "info"
log.maxDays = 7
```

**2. 创建 Systemd 服务文件**

```bash
sudo vim /etc/systemd/system/frps.service
```

写入以下内容（**注意替换路径**）：

```ini
[Unit]
# 服务描述
Description = frp server service
# 在网络和系统日志就绪后启动
After = network.target syslog.target
Wants = network.target

[Service]
Type = simple

# 关键配置：指定工作目录，确保日志和相对路径文件不乱生成
WorkingDirectory = /root/frp

# 启动命令（请将 /root/frp 替换为你的实际绝对路径）
ExecStart = /root/frp/frps -c /root/frp/frps.toml

# 进程异常退出时自动重启，间隔 5 秒
Restart = on-failure
RestartSec = 5s

[Install]
WantedBy = multi-user.target
```

---



### 第三阶段：客户端配置 (内网机器)

假设 frp 解压路径为 `/home/user/frp/`（请根据实际情况修改）。

**1. 编辑** `frpc.toml`

```toml
# ================= 基础配置 =================
# 服务端的公网 IP 或域名
serverAddr = "x.x.x.x"
# 服务端的 bindPort 端口
serverPort = 7000

# ================= 鉴权配置 =================
# 必须与服务端 frps.toml 中的 auth.token 一致
auth.method = "token"
auth.token = "your_secure_password_here"

# ================= 日志配置 =================
# 配合 Systemd 的 WorkingDirectory，日志会生成在 /home/user/frp/frpc.log
log.to = "./frpc.log"
log.level = "info"
log.maxDays = 3

# ================= 代理规则 =================
# 示例1：穿透本地 SSH
[[proxies]]
name = "ssh"
type = "tcp"
localIP = "127.0.0.1"
localPort = 22
# 远程端口，需在服务端防火墙/安全组放行
remotePort = 6000

# 示例2：穿透本地 Web 服务
[[proxies]]
name = "web"
type = "tcp"
localIP = "127.0.0.1"
localPort = 80
remotePort = 6001
```

**2. 创建 Systemd 服务文件**

```bash
sudo vim /etc/systemd/system/frpc.service
```

写入以下内容（**注意替换路径**）：

```ini
[Unit]
# 服务描述
Description = frp client service
# 在网络和系统日志就绪后启动
After = network.target syslog.target
Wants = network.target

[Service]
Type = simple

# 关键配置：指定工作目录，确保客户端日志不乱生成
WorkingDirectory = /home/user/frp

# 启动命令（请将 /home/user/frp 替换为你的实际绝对路径）
ExecStart = /home/user/frp/frpc -c /home/user/frp/frpc.toml

# 进程异常退出时自动重启，间隔 5 秒
Restart = on-failure
RestartSec = 5s

[Install]
WantedBy = multi-user.target
```

---



### 第四阶段：启动并设置开机自启

分别在**服务端**和**客户端**执行以下命令：

```bash
# 1. 重新加载 systemd 配置，使其识别新建的 .service 文件
sudo systemctl daemon-reload

# 2. 设置开机自启
# (服务端执行)
sudo systemctl enable frps
# (客户端执行)
sudo systemctl enable frpc

# 3. 启动服务
# (服务端执行)
sudo systemctl start frps
# (客户端执行)
sudo systemctl start frpc

# 4. 查看服务状态（按 q 键退出）
# (服务端执行)
sudo systemctl status frps
# (客户端执行)
sudo systemctl status frpc
```

---



### 第五阶段：验证与排错

1. **检查进程与日志**：
  ```bash
   # 确认状态是 active (running)
   systemctl status frps

   # 检查日志文件是否乖乖生成在工作目录下
   ls -l /root/frp/frps.log
  ```
2. **如果启动失败**，查看详细报错：
  ```bash
   # 查看 systemd 的底层日志（按 Ctrl+C 退出）
   journalctl -u frps -f
  ```
3. **防火墙提醒**：
  务必在服务端云厂商的安全组或系统防火墙（`firewalld` / `ufw`）中放行以下端口：
  - `7000`（frp 通信端口）
  - `7500`（仪表盘，如启用）
  - 客户端配置中定义的 `remotePort`（如 `6000`、`6001`）
4. **配置文件语法检查**（修改配置后建议先检查）：
  ```bash
   ./frps verify -c frps.toml
   ./frpc verify -c frpc.toml
  ```

