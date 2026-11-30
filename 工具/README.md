# 荧光组化定量工具（ImageJ 内核）

双击 **`启动.bat`** → 浏览器自动打开 → 拖文件夹或粘贴路径 → 出表 → 导出 Excel。
关掉那个黑色命令行窗口就等于退出工具。

## 怎么用

**方式一：拖文件夹**
把整个实验文件夹拖进虚线框（里面每个子文件夹自动算一个分组，比如 `1.正常`、`2.模型`、`3.治疗`），
点「开始分析」。

**方式二：读本地路径**（更快，不用上传）
在输入框粘贴文件夹路径，例如 `D:\实验\荧光组化`，点「扫描并出表」。

> 分组名会自动识别：含「正常/对照」→ 对照组，含「模型」→ 模型组，含「治疗」→ 治疗组，
> 识别不出就用文件夹原名。

## 出什么

| 列 | 含义 |
|---|---|
| 阈值 | ImageJ Auto Threshold 该图算出的阈值 |
| 阳性面积 Area (px) | 阈值内像素数 |
| IOD | 阳性光累计密度值 = Mean × Area（ImageJ 的 IntDen） |
| IOD / 待测面积 | 归一化表达量，组间可比 |
| 面积占比 (%) | 阳性面积 ÷ 整图面积 |

下方自动给每组 均值 ± SD、相对倍数、单因素 ANOVA 的 F 和 P。
点「导出 Excel」得到 xlsx。

## 计算内核

全部由 `lib/ij.jar`（ImageJ）执行，没有自研算法：

```
File > Open                       IJ.openImage()
Image > Color > Split Channels    ColorProcessor.getChannel(1)   ← 取 Red
Image > Type > 8-bit              convertToByte(true)
Image > Adjust > Auto Threshold   AutoThresholder（可切换 13 种算法）
Image > Adjust > Threshold        ThresholdToSelection.convert()
Analyze > Set Measurements        AREA | MEAN | INTEGRATED_DENSITY
Analyze > Measure                 ImageStatistics.getStatistics()
```

「合并图拆 Red 通道」= 对彩色合并图取 R 通道；「只用红通道图片」= 只处理文件名以 `-R` 结尾的图；
「全部图片（不拆分）」= 彩色图直接转灰度。

## 目录

```
启动.bat            双击运行
lib/ij.jar          ImageJ 内核
classes/            编译好的程序
web/index.html      界面
src/                源码（ToolApp.java / Xlsx.java）
```

改源码后重新编译：

```bat
javac -encoding UTF-8 --add-modules jdk.httpserver -cp "lib\ij.jar" -d classes src\ToolApp.java src\Xlsx.java
```

## 常见问题

- **双击没反应 / 窗口一闪就没了**：先看 `工具\启动错误.txt`（程序崩溃时会自动写）；
  还没有的话，在文件管理器地址栏输入 `cmd` 回车，敲下面这行看报什么错：
  ```
  java --add-modules jdk.httpserver -cp "classes;lib\ij.jar" ToolApp
  ```
- **端口被占**：会自动往后找 8766、8767…，以命令行窗口打印的地址为准。
- **没弹浏览器**：手动打开窗口里显示的 `http://127.0.0.1:8765/`。
- **某个算法报错**：少数算法（Minimum、Shanbhag）在低对比图上算不出阈值，换 Default 或 Otsu。
- **杀毒软件拦 java**：这是本地 Java 程序，只监听 127.0.0.1，不联网。

> `启动.bat` 必须保存为 **CRLF 换行 + GBK 编码**。用编辑器改过之后如果又启动不了，
> 八成是被存成了 LF 或 UTF-8，按这个格式另存一次即可。

## 打包给别人

发布包在项目根目录：`荧光组化定量工具.zip`（约 32 MB），解压即用，**对方不用装 Java**。

里面结构：

```
荧光组化定量工具/
├─ 启动.bat         指向内置 runtime，找不到才回退系统 java
├─ 使用说明.txt
├─ app/             classes
├─ lib/ij.jar
├─ web/
└─ runtime/         jlink 生成的精简 JRE（java.base + java.desktop + jdk.httpserver）
```

重新打包（改了代码之后）：

```bat
jlink --add-modules java.base,java.desktop,jdk.httpserver --strip-debug ^
  --no-header-files --no-man-pages --compress=zip-6 --output runtime
```

然后把 `classes→app`、`lib`、`web`、`runtime`、`启动.bat`、`使用说明.txt` 放进同一个文件夹压缩。

