# RAYN 天气 · Android TV 社区版

版本 1.0.7（8），包名 `com.qhwork.rayn`。最低 Android 8.0，系统 WebView 需要 Chromium 108 或更高版本。[下载签名 APK 和 SHA-256 校验文件](https://github.com/markyue/RAYN/releases/tag/android-tv-v1.0.7-community)。

适用于 C3S 社区套件中的独立 RAYN 应用。仅限同签名安装包覆盖升级。与其他发行渠道的 APK 可能同包名、不同签名，升级前请核对来源。

## 使用

- 首次打开时，手动搜索或按省市选择，也可以点「根据当前信息定位」。选定后会在本机记住这座城市，不必收藏。重启不自动查 IP。
- 设置第一项「按 IP 估算城市」默认关闭。开启后，仅当主动定位且系统没有提供位置时请求 [IP9](https://www.ip9.com.cn/)。服务会看到网络出口 IP。用户拒绝系统授权后，要另行确认才会使用网络估算。
- 仅在中国大陆省市唯一匹配时显示候选。网络出口可能偏到邻市，使用代理时偏差可能更大。请选择「使用此城市」或「手动选择」。未确认的建议、设备坐标和原始 IP 不写入城市记录。关闭开关保留已选城市。
- 应用下次打开显示上一次手选的城市。桌面组件使用首次确认的城市，以后可单独点「设为桌面」更改。
- 电视横屏首页展示实况、最多 8 个未来小时和含今天的最多 5 天。空气质量、穿衣和预警位于底部。选择小时或日期查看详情，选「每日预报」查看完整预报。向下移动到下一屏查看其他气象指标和地图。

界面、地图图形、月面图和国内地名库都在安装包中。实时天气、空气质量、海况、雷达和目录未收录的地名需要设备连接相关服务。若气象服务暂时无法访问，仍可查看地名列表、切换城市及管理收藏。应用不会用样张冒充实况。详见[隐私说明](../PRIVACY.md)和[数据来源](../NOTICE.md)。

## 天气查询和权限

地名先在本机查找。联网搜索时，手机会按需向 Open-Meteo 和 Wikidata 发送输入的名称。向 ROR 核实地点时只发送公开的条目编号，不发送搜索词。Wikidata 和 ROR 都不会收到设备的定位坐标。与其他网络服务一样，服务商可以看到设备的网络地址。

选择具体地点后，天气服务使用该地点的参考坐标查询预报。建议中的学校名称只用于帮助选城。查询天气和保存收藏时，应用使用其所在城市，不保存校名。仅在主动定位且设备有可用定位服务时申请大致位置。安装包不含账户令牌或付费接口密钥。

穿衣建议和天气风险提示由手机根据已有天气数据生成。打开预警详情后，支持的中国大陆地点会读取中国气象局的全国通报索引，在本机按行政区筛选，再请求匹配的公开通报原文。这些请求不附加搜索词或经纬度，数据服务仍能看到设备的网络地址和请求的通报编号。列表只收录近 24 小时的部分通报，未查到匹配通报也可能有预警。可点链接在浏览器查看[中央气象台预警信号](https://www.nmc.cn/publish/alarm.html)。美国地点使用所选地点坐标向美国国家气象局查询生效中的预警。遇到灾害风险请以当地气象部门最新发布为准。

预报、海况和 CAMS 空气质量来自 [Open-Meteo](https://open-meteo.com/en/terms)，雷达视地点使用 NOAA 或 [RainViewer](https://www.rainviewer.com/api.html)。公开免费接口有非商业用途和调用频率限制，同一网络下的设备可能共享额度。实际可用性取决于设备网络及地区覆盖。商业分发前请核对各服务的许可。

## 构建

需要 JDK 17 或 21、Node.js 20+、Android SDK Platform 36、Android Build Tools 36.0.0、zip 和 unzip。将 `ANDROID_HOME` 指向本地 SDK，在仓库根目录执行以下命令。

```sh
npm --prefix Web ci
bash Android/build.sh
```

未提供签名信息时输出 `Android/out/RAYN-unsigned.apk`，仅用于检查。要生成自己的安装包，请使用你保管的 PKCS#12 密钥和仅本机可读的密码文件，放在仓库之外。密钥密码与密钥库密码需要相同。用同一签名和递增的 `versionCode` 才能覆盖安装后续版本。

```sh
export RAYN_KEYSTORE="$HOME/.rayn/release.p12"
export RAYN_KEY_ALIAS=rayn
export RAYN_STORE_PASS_FILE="$HOME/.rayn/release.pass"
export PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH"
bash Android/build.sh
python3 Android/test/check-apk.py
```

如需校验升级包，在上述检查命令后加 `--upgrade-from 旧版文件.apk`。检查会核对包名、递增版本号和签名证书。还可在不运行模拟器的情况下测试天气服务、外链、脚本策略和预警索引的读取限制。

```sh
mkdir -p Android/out/tests
javac --release 8 -encoding UTF-8 -d Android/out/tests Android/src/com/qhwork/rayn/{WeatherPolicy,AlertIndex}.java Android/test/*.java
java -cp Android/out/tests com.qhwork.rayn.WeatherPolicyTest
java -cp Android/out/tests com.qhwork.rayn.AlertIndexTest
```

`assets/index.html` 的内容来自实时版 [Web](../Web/README.md)。打包时将网页端的预警索引地址替换为固定的公开 RSS 地址，再计算内置脚本的 SHA-256。WebView 将应用内置的 HTTPS 地址直接映射到此文件。顶层页面只加载内置内容。数据服务按主机和路径限定，用户主动点击的来源链接由系统浏览器打开。未启用文件访问、明文 HTTP、调试接口或 JavaScript 原生桥。设备返回手势按应用内历史逐层退出。

全国通报索引与 IP9 分别使用固定 HTTPS 路径。通报索引读取器不接收页面传来的网址或请求头，不跟随重定向，不带 Cookie，限制响应为 2 MiB，并设定连接和读取超时。通报原文由 WebView 直接读取，地址须匹配指定目录和时间格式。


### 定位回归

在 Web 目录运行 `npm test`。Android 原生定位测试使用 Android 自带的 `org.json`，在宿主 JVM 上可使用兼容的 JSON-Java 库。将本地 JAR 的路径赋给 `JSON_JAR`，在仓库根目录执行以下命令。

```sh
javac --release 8 -encoding UTF-8 -cp "$JSON_JAR" -d Android/out/tests Android/src/com/qhwork/rayn/{WeatherPolicy,NetworkCity}.java Android/test/network/NetworkCityTest.java
java -cp "Android/out/tests:$JSON_JAR" com.qhwork.rayn.NetworkCityTest
```
