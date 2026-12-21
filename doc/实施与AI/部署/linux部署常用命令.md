# Linux 服务部署常用命令汇总（适合Java后端部署，精简实用版）

## 一、目录 & 文件操作
```bash
# 查看当前所在路径
pwd

# 列出目录内容
ls
ls -l        # 详细信息（权限、大小、时间）
ls -lh       # 人性化显示文件大小（KB/MB）

# 切换目录
cd /opt/server    # 进入指定目录
cd ..             # 返回上一级
cd ~              # 回到家目录

# 创建目录
mkdir /opt/server
mkdir -p /opt/server/mock/logs   # -p 递归创建多级目录，不存在父目录自动建

# 复制
cp a.jar /opt/server/            # 复制文件
cp -r folder1 folder2            # -r 复制整个文件夹

# 移动 / 重命名
mv old.jar new.jar               # 同目录=重命名
mv xxx.jar /opt/server/          # 移动文件到目标路径

# 删除
rm file.txt                      # 删除文件
rm -rf folder                    # -r递归删目录，-f强制删除，⚠️谨慎使用！

# 查看文件内容
cat app.log                      # 一次性输出全部内容（小文件）
tail -f app.log                  # 实时滚动看日志（Java服务最常用）
tail -n 200 app.log              # 查看最后200行
less app.log                     # 分页查看，q退出

# 编辑文件
vi application.yml
vim application.yml
# vi操作：i进入编辑，ESC，:wq保存退出，:q!不保存退出

# 查看文件大小、磁盘占用
du -sh .                         # 当前目录总大小
df -h                            # 查看服务器磁盘分区
```

## 二、Java 服务（护理 / HIS mock）

护理目录约定：`/opt/nursing/`（与 [部署文档.md](./部署文档.md) 一致）。启动前必须 `cd` 进去，否则找不到同级 `his-lib/`（HIS adapter）。普通用户不要监听 80，用 8080。外置 `application-mysql.properties` 的 JDBC 库名用 **`nursing`**（本地开发库为 `nursing_dev`，见 [部署文档.md](./部署文档.md) §3）。

```bash
java -version                    # 需要 25

# 停旧进程再启（先进入 jar 所在目录）
pkill -f nursing-1.0.0-beta.jar
cd /opt/nursing
# -Xms/-Xmx 为 JVM 堆内存（初始/最大），两者设成一样；机器最低 16G，示例按 16G 最低配置（堆 10g、元空间 880m）；这里只演示临时启动，生产完整参数见 部署文档.md §5.1
nohup java -Xms10g -Xmx10g -XX:MaxMetaspaceSize=880m -jar nursing-1.0.0-beta.jar > nursing.log 2>&1 &

# 确认起来了
grep -E "Started NursingApplication|APPLICATION FAILED" nursing.log
ss -tulnp | grep 8080

# 看日志
tail -n 200 nursing.log
tail -f nursing.log
tail -f logs/nursing-error.log   # 只看 ERROR

# 进程
jps -l
ps -ef | grep nursing-1.0.0-beta.jar

# 停止
kill 进程PID                     # 优雅关闭
kill -9 进程PID                  # 卡死才用
pkill -f nursing-1.0.0-beta.jar

# 谁在听端口
ss -tulnp | grep 8080
```

HIS 模拟器同理，工作目录换成它自己的目录：

```bash
cd /opt/server
nohup java -jar neusoft-mock.jar > neusoft-mock.log 2>&1 &
pkill -f neusoft-mock.jar
```

## 三、防火墙 firewalld（CentOS / OpenEuler）

放行、关闭都要 `--permanent`，然后 `--reload` 才生效。

```bash
# 查看已放行端口
firewall-cmd --list-ports

# 永久开放（示例 8080）
firewall-cmd --permanent --add-port=8080/tcp
firewall-cmd --reload

# 关闭指定端口（示例：关掉之前放行的 80）
firewall-cmd --permanent --remove-port=80/tcp
firewall-cmd --reload
firewall-cmd --list-ports        # 确认列表里没有 80/tcp

# 防火墙开关
systemctl status firewalld
systemctl start firewalld
systemctl stop firewalld
```

## 四、系统、进程、资源查看
```bash
# 查看服务器资源（CPU内存实时监控）
top
htop                             # 更美观，需要安装

# 查看内存
free -h

# 查看CPU信息
lscpu

# 查看系统版本
cat /etc/os-release

# 查看主机名
hostname

# 查看公网/内网IP
ip a

# 查看进程树
pstree
```

## 五、权限操作
```bash
# 修改文件所有者
chown lijian:lijian /opt/server/neusoft-mock.jar

# 修改权限
chmod 755 start.sh               # 给脚本执行权限
chmod +x start.sh                # 直接添加执行权限
```

## 六、压缩解压
```bash
# zip
unzip file.zip
zip -r target.zip folder/

# tar.gz（最常用）
tar -zcvf package.tar.gz /opt/server/    # 压缩
tar -zxvf package.tar.gz                 # 解压到当前目录
tar -zxvf package.tar.gz -C /opt/        # 解压到指定目录
```

## 七、传输文件（本机 ↔ 服务器）
```bash
# 本地传到服务器（本地终端执行）
scp localfile.jar lijian@服务器IP:/opt/server/

# 服务器下载文件到本地（本地终端执行）
scp lijian@服务器IP:/opt/server/neusoft-mock.jar ./
```

## 八、Caddy（对外 80，反代到护理 8080）

完整步骤见 [部署文档.md](./部署文档.md) §6。常用：

```bash
which caddy
caddy version
systemctl status caddy --no-pager
caddy validate --config /etc/caddy/Caddyfile && systemctl reload caddy
curl -I http://127.0.0.1/nursing/
curl -I http://127.0.0.1/api/
journalctl -u caddy -f
```

静态目录：`/usr/share/caddy/`；配置：`/etc/caddy/Caddyfile`。

## 九、systemd 服务（护理 jar 开机自启）

`WorkingDirectory` 必须是 jar 所在目录，护理才能找到 `his-lib/`。示例 `/etc/systemd/system/nursing.service`：

```ini
[Unit]
Description=nursing
After=network.target

[Service]
User=lijian
WorkingDirectory=/opt/nursing
# 此处为单元文件写法示例；-Xms/-Xmx 两者设成一样、机器最低 16G（堆 10g）；生产请把 §5.1 的完整参数一并写入 ExecStart
ExecStart=/usr/bin/java -Xms10g -Xmx10g -XX:MaxMetaspaceSize=880m -jar nursing-1.0.0-beta.jar
SuccessExitStatus=143
Restart=on-failure

[Install]
WantedBy=multi-user.target
```
```bash
# 加载、启停
systemctl daemon-reload
systemctl start nursing
systemctl stop nursing
systemctl restart nursing
systemctl enable nursing          # 开机自启
systemctl disable nursing
systemctl status nursing
journalctl -u nursing -f          # 实时看服务日志
```

## 十、小技巧
```bash
# 查找文件
find /opt -name "*.jar"

# 搜索文本，日志里查报错
grep "Exception" nursing.log
grep -E "Started NursingApplication|APPLICATION FAILED" nursing.log

# 清屏
clear

# 历史命令
history
```