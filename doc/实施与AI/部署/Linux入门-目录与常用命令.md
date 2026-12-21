# Linux 入门：目录介绍与常用命令

> 面向：不熟悉 Linux、需要在服务器上部署护理后台（`java -jar`）的同学  
> 系统：Alibaba Cloud Linux / Ubuntu / CentOS 系等通用写法  

---

## 1. 和 Windows 的粗略对应

| Windows | Linux |
|---------|--------|
| 盘符 `C:\`、`D:\` | 没有盘符，一切从 `/`（根）开始 |
| `C:\Users\管理员` | root 用户：`/root`；普通用户：`/home/用户名` |
| `D:\apps\某程序` | 常放 `/opt/某程序` |
| 资源管理器 | FinalShell / Xftp 左栏，或命令 `ls` |
| `\` 路径分隔 | `/` 路径分隔 |

登录后先看自己在哪：

```bash
pwd
```

---

## 2. 常见目录介绍

根目录是 `/`，下面常见这些：

| 目录 | 作用 | 要不要动 |
|------|------|----------|
| `/root` | root 登录后的家目录（默认常在这里） | 可放临时文件，**业务别长期堆这里** |
| `/home` | 普通用户家目录 | 有普通用户时用 |
| `/opt` | 第三方软件、自己部署的应用 | **推荐放 jar、配置、模板** |
| `/etc` | 系统与软件配置 | 改前先备份；新手少动 |
| `/var` | 经常变化的数据 | 日志多在 `/var/log` |
| `/var/log` | 系统与服务日志 | 排错时看 |
| `/usr` | 系统安装的程序、库 | 一般不手改 |
| `/bin`、`/sbin` | 基本命令 | 不用管 |
| `/tmp` | 临时文件 | 重启可能清空 |
| `/mnt`、`/media` | 挂载磁盘、U 盘等 | 挂载时用 |
| `/dev` | 设备文件 | 不要手动乱删 |
| `/proc`、`/sys` | 内核/进程信息 | 只读了解即可 |

### 部署护理后台时建议目录

完整步骤、HIS 外置 jar、配置项见 **[部署文档.md](部署文档.md)**。示意：

```text
/opt/nursing/
  nursing-1.0.0-beta.jar
  application-mysql.properties
  his-lib/                        # 厂家 adapter，详见部署文档
  data/uploads/
```

```bash
cd /opt/nursing
java -jar nursing-1.0.0-beta.jar
```

---

## 3. 路径写法

```bash
/opt/nursing/xxx.jar     # 绝对路径：从根写起
./data                   # 相对路径：当前目录下
../                      # 上一级目录
~                        # 当前用户家目录（root 即 /root）
```

---

## 4. 常用命令

### 4.1 目录与文件

```bash
pwd                      # 显示当前目录
ls                       # 列出文件
ls -la                   # 含隐藏文件、详细信息
cd /opt/nursing          # 进入目录
cd ..                    # 返回上一级
cd                       # 回到家目录
mkdir -p /opt/nursing    # 创建目录（中间不存在也一并建）
cp a.jar b.jar           # 复制文件
cp -r dir1 dir2          # 复制目录
mv old.txt new.txt       # 重命名或移动
rm file.txt              # 删除文件（慎用）
rm -rf 某目录            # 删除目录（极危险，确认路径再执行）
```

### 4.2 查看与编辑

```bash
cat application-mysql.properties     # 整文件打印
less 某日志文件                       # 翻页看（q 退出）
tail -n 50 某日志                     # 看末尾 50 行
tail -f 某日志                        # 持续看最新日志（Ctrl+C 停）
nano application-mysql.properties    # 简单编辑（Ctrl+O 保存，Ctrl+X 退出）
# 也可用 FinalShell 图形编辑，不必先学 vim
```

### 4.3 权限（偶尔会碰到）

```bash
chmod +x start.sh                    # 给脚本可执行权限
chown -R root:root /opt/nursing      # 改所有者（按院方规范来）
```

提示 `Permission denied` 时：确认是否用 root/有权限的用户，或找运维开权限。

### 4.4 进程与端口

```bash
ps aux | grep java                   # 看 Java 进程
kill 进程号                          # 结束进程（先 ps 查号）
kill -9 进程号                       # 强制结束（慎用）
ss -lntp | grep 8080                 # 看 8080 是否在监听
# 若无 ss： netstat -lntp | grep 8080
```

### 4.5 软件安装（按发行版）

**Alibaba Cloud Linux / CentOS 系：**

```bash
yum install -y java-25-openjdk       # 护理后端最低 JDK 25
yum install -y libreoffice           # 需要转 PDF 时
```

**Ubuntu / Debian：**

```bash
apt update
apt install -y openjdk-25-jdk        # 护理后端最低 JDK 25
apt install -y libreoffice-writer    # 转 PDF 常用
```

具体包名以院方/云镜像文档为准；不确定时把系统版本和报错贴给 AI。

### 4.6 下载与解压

```bash
wget https://示例/文件.jar           # 下载（有的环境无外网）
tar -xzf xxx.tar.gz                  # 解压 .tar.gz
unzip xxx.zip                        # 解压 zip（需已安装 unzip）
```

文件更建议用 **FinalShell / Xftp 拖拽上传**。

### 4.7 磁盘与内存（粗看）

```bash
df -h                                # 磁盘剩余
free -h                              # 内存
top                                  # 实时占用（q 退出）
```

---

## 5. 护理后台：从登录到跑起来（最短路径）

部署清单、HIS adapter、配置与打包见 **[部署文档.md](部署文档.md)**。最短命令示例：

```bash
mkdir -p /opt/nursing
# 上传 jar / 配置 / his-lib（见部署文档）
cd /opt/nursing
java -jar nursing-1.0.0-beta.jar
```

后台跑（关闭 SSH 也不停）示例：

```bash
cd /opt/nursing
# -Xms/-Xmx 是 JVM 堆内存（初始/最大），两者设成一样；机器最低 16G，示例按 16G 最低配置（堆 10g）；生产完整参数见 部署文档.md §5.1
nohup java -Xms10g -Xmx10g -jar nursing-1.0.0-beta.jar > app.log 2>&1 &
tail -f app.log
```

正式环境建议做成 **systemd 服务**（开机自启），可再单独写一版服务文件。

---

## 6. 安全提醒（医院环境尤其注意）

- 能不用 root 日常操作最好；测试机临时用 root 可以，生产按院方规范建专用账号。
- `rm -rf` 前务必 `pwd` + `ls` 确认路径。
- 数据库密码、JWT 密钥不要提交到 Git；用服务器外置配置。
- 库名：本地开发 `nursing_dev`，服务器/测试发布 `nursing`；改 `application-mysql.properties` 里 JDBC URL 的库名即可（见 [部署文档.md](部署文档.md) §3）。
- 改系统配置（`/etc`）前先备份副本。

---

## 7. 不会时怎么办

1. 用 FinalShell 看目录、传文件。  
2. 把**完整报错**和系统类型（如 Alibaba Cloud Linux）发给 AI，让它给出可复制命令。  
3. 先在测试机练，再进医院正式环境（麒麟/UOS 等再按院方文档适配）。

---

## 8. 命令速查（可打印）

```bash
pwd          ls -la       cd 目录
mkdir -p     cp    mv     rm（慎）
cat / less / tail -f
ps aux | grep java
ss -lntp | grep 8080
df -h        free -h      top
cd /opt/nursing && java -jar xxx.jar
```
