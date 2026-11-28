# 英文听写

一个使用 DeepSeek 实时出题、Edge TTS 美式语音朗读的四空英文听写练习。电脑版在 Edge / Firefox 中运行；Android 版复用同一网页，并内置语音合成后端。

## 电脑版

双击 [start.bat](start.bat)，程序会自动安装依赖、启动本地服务并用 Edge 打开。练习期间请保持 **English Dictation** 语音服务窗口开启；如果服务启动失败，窗口会保留错误信息。不要直接双击 `index.html`。

也可以手动运行：

```powershell
npm install
npm start
```

然后访问 `http://127.0.0.1:8767`。首次使用在页面中填入自己的 DeepSeek API Key。

- **出题**：浏览器直接请求 DeepSeek（`deepseek-chat`），用内置的 686 个词实时生成一句四空听写。同一单词在最近 10 题内不会重复；在复习和避重规则之后，优先选择使用次数较少的词。
- **复习**：答错的词会在之后的第 4 题强制出现，可打破 10 题避重；复习答对后恢复正常，再次答错则重新安排到 4 题后。跳过复习题造成的安排冲突会依次顺延，复习进度保存在本地。
- **切题**：做当前题时同时准备下一题和美式英语音频。切题后直接显示并自动播放一遍。生成会修复常见 JSON 格式问题并自动重试，连续 50 次失败才暂停。
- **快捷键**：按 `Alt + L` 时，有空未填就从头重播，填完四空就核对答案，核对后进入下一题。`Alt + N` 从头重播语音。
- **朗读**：调用微软 Edge TTS，使用 12 种 `en-US` 成年声线；每轮各用一次，相邻题目不重复，重播保持原声线。Edge、Firefox 和 Android 使用相同的语音服务。
- **统计**：右侧显示总正确率、最近 5 段语音的正确率，以及题库覆盖进度。提交后每个答对的空为对应词条记一次，答错和留空的词继续安排复习。每个词刷过一遍为 100%，两遍为 200%，进度条显示本轮覆盖。
- **错题**：严格区分大小写和单复数。核对后，错答会在原位置加删除线，原输入框会直接填入正确答案；检查结果和错题库都会显示中文释义，错词、正确词形和作答时间保存在本地。

电脑版需要 Node.js 18+。旧版直接双击 `index.html` 保存的浏览器记录不会自动迁移到本地服务地址。

## IR / RI 专项练习

点主页的「IR / RI 专项练习」进入。每题从原词库选三个词，由 DeepSeek 生成一句英文，并用轮换的美式声线朗读。每个词只挖掉 `ir` 或 `ri`，每题必含两种组合，随机决定哪种出现两次。

- 按 `I` 选 `IR`，按 `R` 选 `RI`，或点选屏幕上的按钮。选择后自动定位下一空，也可点回任一空修改。
- 选完按 `Enter` 核对，再按一次进入下一题；`Alt + N` 重播。下一题和语音在后台预取。
- 错题记录和全时、最近 10 题正确率与普通听写分开保存；正确率按空计算。

## Android 版

从 [GitHub Releases](https://github.com/pellx/english-dictation/releases) 下载 `English-Dictation-1.1.0.apk`，在 Android 8.0 或更新版本上安装。系统可能提示允许安装未知来源应用，这是侧载 APK 的正常提示。

1. 打开“英文听写”，在页面中填入自己的 DeepSeek API Key。
2. 点击开始，应用会实时生成题目并准备语音。
3. 与电脑版一样，答错记录、统计、复习安排和覆盖进度会保留在应用本地。

Android 版是原生 Java WebView 壳，不是重新实现的另一套练习逻辑。网页和 686 词词库随 APK 打包；内置服务仅监听本机回环地址，用于把网页的语音请求转发到微软 Edge TTS。无需 Node.js，也不需要额外启动服务。

> 手机首次播放需要联网。如果系统或省电策略限制后台网络，请在切题或重播失败时检查网络后重试。

### 从源码构建 APK

需要 JDK 17+、Android SDK Platform 35 和 Build-Tools 35.0.0，并设置 `ANDROID_HOME` 或 `ANDROID_SDK_ROOT`。在项目根目录执行：

```powershell
.\tools\build-apk.ps1
```

脚本会先同步 `index.html` 到 Android assets，再调用 Gradle Wrapper。没有配置签名时，输出在 `release` 目录中的 APK 是 **unsigned**，不能直接安装。

发布安装包时，推荐在仓库外的 `%LOCALAPPDATA%\EnglishDictation\signing-v1\keystore.properties` 中配置本地签名文件。也可以使用已被 Git 忽略的 `android/.signing/keystore.properties`；两者同时存在时优先使用后者。配置文件格式如下：

```properties
storeFile=dictation-release.p12
storePassword=你的密钥库密码
keyAlias=dictation
keyPassword=你的密钥密码
```

再次执行构建脚本会调用 Android 官方 `zipalign` 和 `apksigner`，输出并验证签名 APK。请长期、安全地保存签名密钥；丢失后无法以同一应用身份覆盖升级。

## 数据与隐私

- 本仓库不包含 DeepSeek API Key、个人错题记录、统计数据或签名密钥。
- API Key 只保存在当前页面内存中，不写入 `localStorage`，不随应用备份，也不会上传到本仓库；刷新或重新打开应用后需要重新填写。
- API Key 仅随出题请求直接发送到 `https://api.deepseek.com`。
- 完整英文句子会发送到微软语音服务以生成音频；不会发送 DeepSeek API Key。
- 错题、正确率、复习安排和覆盖进度使用浏览器 `localStorage` 或 Android 应用私有存储。卸载应用或清除浏览器/应用数据会删除这些记录。
- 词库文件 [data/words.json](data/words.json) 是应用数据，特意保留在仓库中。
- 项目无广告、统计上报或第三方账号系统。DeepSeek 与微软在线服务适用各自的隐私政策。

## 文件

- `index.html`：完整单页练习应用；Android 打包时原样复制。
- `server.js`：电脑版本地静态网页及 Edge TTS 服务。
- `data/words.json`：686 词条，和网页内嵌词库一致。
- `android/`：WebView 壳、内置语音后端、固定版本的语音依赖及构建配置。
- `tools/build-apk.ps1`：同步网页、构建、对齐、签名和验证 APK。

Android 依赖版本、校验值和许可证见 [android/licenses/README.md](android/licenses/README.md)。
