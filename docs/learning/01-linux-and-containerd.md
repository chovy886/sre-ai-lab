# 容器为什么能启动却写不了文件？

kubelet 通过容器运行时接口（CRI）请求 containerd 拉镜像、创建并启动容器。进程访问磁盘时，Linux 会检查这个进程的用户身份与文件权限。

在 S3，`hostPath` 把主机的 `/var/lib/prometheus` 挂到容器的 `/prometheus`。两个路径指向同一份数据。镜像里的 Prometheus 使用用户编号 65534 运行，自动创建的目录归 root 所有，权限 0755 只允许属主写入。

当时镜像已拉取，进程刚启动便在创建 `queries.active` 时收到 `permission denied`。修正主机目录属主后恢复。遇到类似问题，先看报错里的文件路径，再对照挂载位置和进程身份。[故障记录](../../aiops/diagnostics/history/2026-12-07-AIOPS-006-prometheus-crashloop.md)

**复盘**　重建 Pod 为什么可能重复报错？新进程仍会挂载同一主机目录，目录的属主和权限会保留。
