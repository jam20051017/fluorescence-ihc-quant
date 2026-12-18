# 免疫组化定量工具（ImageJ 内核）

明场 IHC 切片 → 阳性面积与 IOD → 按「组化数据.xlsx」格式出表。

## 为什么不直接照搬荧光版

荧光是**暗背景 + 亮信号**，取通道后直接阈值即可。
IHC 是**亮背景 + 暗棕色沉淀**，方向相反：

- DAB 棕色（R>G>B）在**蓝通道吸收最强、最暗** → 取 Blue 通道，阳性最突出
- 取完通道必须 `Edit > Invert`，把「暗阳性」翻成「亮对象」，才符合 ImageJ
  Auto Threshold 的默认假设（前景比背景亮）
- IOD 在反相图上算：`Σ(255 − 蓝通道值)`，染色越深值越大，与荧光口径同向

按 `组化数据.xlsx` 反推：对照组 `IOD/Area ≈ 82`、模型组 `≈ 145`，正是一张「反相后平均灰度 82~145」的量级，印证了这个口径。

## 图像流程（等价于 ImageJ 菜单）

```
File > Open
Image > Color > Split Channels      → Blue
Image > Type > 8-bit
Edit > Invert
Image > Adjust > Auto Threshold     → AutoThresholder（默认 Default）
Image > Adjust > Threshold → Create Selection
Analyze > Set Measurements / Measure
```

代码位置：`src/IHCTool.java` 的 `pickChannel()` + `measure()`。

## 三个必须注意的 API 点

1. `ColorProcessor.getChannel(n)` 返回 `byte[]`，要包成 `ByteProcessor`，不能直接当 `ImageProcessor` 用
2. `ip.setThreshold()` 之后直接 `ImageStatistics.getStatistics(ip,...)` **不会按阈值裁剪**，
   Area 会等于整图。必须先 `new ThresholdToSelection().convert(ip)` 拿到 ROI 再测
3. 反相后背景为 0、对象为亮，`setAutoThreshold(algo, true, NO_LUT_UPDATE)` 的
   `darkBackground=true` 才正确

## 自检

```bash
python make_test_images.py    # 生成 _test_ihc/：3 组 × 3 张模拟 IHC 图
java --add-modules jdk.httpserver -cp "classes;lib\ij.jar" IHCTool
```

模拟图实测（Default 算法）：对照组 2.49 → 治疗组 10.49 → 模型组 23.61，单调且组间分离，链路正常。

## 打包

```bash
javac -encoding UTF-8 --add-modules jdk.httpserver -cp "lib\ij.jar" -d classes src/IHCTool.java src/Xlsx.java
python pack.py
```

`pack.py` 会从 `../_build_ihc/runtime` 拷 runtime，需要先跑一次 `jlink`（命令见根目录 README）。
输出 `免疫组化定量工具.zip`（约 32 MB）。

## 导出格式

```
A1 = IHC
第2行 = 分组 | 阳性面积Area | 阳性光累计密度值IOD | 样本待测面积 | 阳性光累计密度值/待测面积
第3行起 = 数据，E 列 =C{n}/D{n}
同组只在首行写组名
```

`Xlsx.build(rows, sheetName, headerRow)` 的第三个参数就是表头行序号（组化传 1）。
