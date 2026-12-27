# 晨听 1.6 部署与复现

## 服务端

默认路径为 Amazon Linux 上 ec2-user 的 ~/morning-radio。使用 Python 3.9 或更新版本。首次安装在项目目录执行以下命令。升级保留原 token、授权、签名和密钥。

```sh
umask 077
mkdir -p cache tmp
test -e token || python3 -c 'import secrets;print(secrets.token_hex(24))' >token
python3 -B -m unittest test_zipvoice
```

按 README 配置 DeepSeek 以生成完整稿。完成下节模型安装后运行 bash deploy.sh，随后按 README 配对。服务只监听回环地址。管理设备可选择 ZipVoice、豆包或手机语音，已有选择优先。ZipVoice 不发送音频给云端。Git 仅跟踪源码和说明，禁止强制添加缓存、配对资料、签名、密钥、参考音频、转写或模型。

## 离线合成

在项目的同级目录创建 voice-audition/env 虚拟环境，使用该环境的 pip 安装 sherpa-onnx==2.0.4 numpy==2.0.2 lameenc==1.8.2。以下命令在项目目录执行，需 curl、tar、bzip2 和 ffmpeg。

```sh
set -eu
umask 077
mkdir -p ../radiozip
cd ../radiozip
base=https://github.com/k2-fsa/sherpa-onnx/releases/download
model=sherpa-onnx-zipvoice-distill-int8-zh-en-emilia
curl -fL "$base/tts-models/$model.tar.bz2" -o model.tar.bz2
echo '77219c8b40f4ee8d73a7f902305ff6c1128ef9b54461c41b4ca6ed890b6c2803  model.tar.bz2' | sha256sum -c -
tar xjf model.tar.bz2
cd "$model"
curl -fL "$base/vocoder-models/vocos_24khz.onnx" -o vocos.onnx
echo 'bcb3b970e384161c4d634f0bb9e999ff1c471b34c9bc0b1049a5014065ed3cc0  vocos.onnx' | sha256sum -c -
```

在模型目录私下准备已授权录音。原配置截取 20.3 至 23.6 秒，用 ffmpeg -ss 20.3 -i "$INPUT" -t 3.3 -ac 1 -ar 24000 short.wav，另存逐字稿为 UTF-8 prompt.txt。使用其他录音时选择同样时长并更新转写。没有原参考无法复现同一音色。单线程、4 步，按句循环试听稿的速度和停顿参数，按段归一化，通常为 128 kbps，超过 68 秒降至 64 kbps。新稿没有试听稿的人工逐句重录，语气和读音会有差异。

北京时间 00:35 至 04:35 每小时检查前一天完整稿，仅补缺段，任务不重叠。CPU 上限为单核 45%，内存上限 420 MiB，交换上限 160 MiB。可用内存与空闲交换合计不足 500 MiB 时跳过，磁盘不足 180 MiB 停止写入。查看 systemctl list-timers morning-zipvoice.timer 和 journalctl -u morning-zipvoice.service。用 sudo systemctl disable --now morning-zipvoice.timer 停止调度，正在运行的任务另用 sudo systemctl stop morning-zipvoice.service。

资源不足时可在可信的离线机器运行。通过私有渠道仅复制当期 cache/issue-YYYY-MM-DD.json 和上述合成所需文件，在同一北京时间日期的项目根目录执行 OPENBLAS_NUM_THREADS=1 MALLOC_ARENA_MAX=1 ../voice-audition/env/bin/python -B zipvoice.py。确认两端稿件 revision 相同，通过受信管理 SSH 用 rsync 默认临时文件模式回传对应 cache/voice-版本号-3-段号.mp3 至服务端 cache，权限 0600。不要上传到 GitHub。手机提前 15 分钟取稿，需预留下载时间，缺段或解码失败使用手机 TTS。手机端需安装离线中文语音并允许精确闹钟。

## Android 和发布

将 JDK 17 安装在 jdk/，将 Android SDK Platform 34 和 Build Tools 34 解压至 android-34/ 和 android-14/。从 Maven Central 获取 com.github.mwiede:jsch:2.28.9，从 Google Maven 获取 com.android.tools:r8:9.6.3，分别放入 lib/jsch.jar 和 lib/r8.jar，执行 sha256sum -c lib/jsch.sha256。原应用升级需私下恢复 release.p12、signing.pass，独立分支自行签名时同步修改 build.sh、publish.py 和 src/Release.java 的证书摘要，不能覆盖安装原版。

执行 bash build.sh，复查 APK 文件列表、DEX、签名、版本和 SHA-256。bash publish.sh 仅更新配对设备的私有下载通道。GitHub 登录后先确认目标、可见性、权限、现有分支和历史。已有项目在远端分支基础上整合，禁止覆盖原内容。每次提交核查 git diff --cached 和历史，正常推送并核对提交号。GitHub Release 只附审核过的 MorningRadio.apk 和 MorningRadio.apk.sha256。不要附带工作目录、私有音频或签名材料。

## 换机恢复与验收

1. 从公开仓库检出已核对的提交。源码与发布包不能恢复签名私钥、音色或服务凭据。先在可信设备上核对私有文件的 SHA-256，私有目录使用 0700，文件使用 0600。签名库与口令分开加密保存，只在构建机使用。恢复已有的 short.wav 和 prompt.txt 时跳过截取步骤。
2. 沿用上文默认目录和账户。按需恢复令牌或生成新令牌，重新配置 API 密钥。检查服务单元中的路径和运行账户。部署前执行 python3 -B -m unittest test_zipvoice。部署后确认主服务正常、监听仅限回环、夜间定时器已启用。服务已有昨日日报和对应原始缓存后，在含有效 token 的项目目录执行 python3 -B -m unittest，完整测试会访问本机服务。避免两机同时付费生成。
3. 通过独立可信渠道核对新机 SSH 主机公钥，再按 README 逐台重新配对。保留管理员登录，勿复制旧机主机私钥或覆盖授权文件。先验证只读设备能取稿且无法更改密钥，再单独授权管理设备。
4. 在北京时间预取前检查前一天的完整稿。按同一 revision 核对每段音频是否齐全、可解码，并在真机上验证预取、锁屏闹钟与断网播放。缺段时手机可能降级到本地语音，听到声音不能证明整期离线合成成功。
5. 从同一 Release 下载 APK 和摘要文件，在下载目录运行 sha256sum -c MorningRadio.apk.sha256，并用 apksigner verify --print-certs MorningRadio.apk 比对构建脚本固定的证书摘要。需要恢复应用内更新时，按 README 重新发布到私有通道并验证手机查询结果。
