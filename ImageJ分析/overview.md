# 荧光组化定量 — ImageJ 算法版

## 用的什么

全部计算由 ImageJ 自己做，没有一行自研像素运算：

| 环节 | ImageJ 菜单 | 实际调用的类 |
|---|---|---|
| 打开 | File > Open | `IJ.openImage()` |
| 取红通道 | Image > Color > Split Channels | `ColorProcessor.getChannel(1)` |
| 灰度化 | Image > Type > 8-bit | `convertToByte()` |
| **阈值** | Image > Adjust > Auto Threshold → **Default** | `AutoThresholder`（ImageJ 自带 16 种算法全跑过） |
| 选区 | Threshold > Create Selection | `ThresholdToSelection.convert()` |
| 测量 | Analyze > Set Measurements → Measure | `ImageStatistics` |

- **Area** = 阳性面积（像素）
- **IntDen（IOD）** = 阳性光累计密度值 = Mean × Area
- **样本待测面积** = 1920 × 980 = 1,881,600 px

## 结果（Default 算法，n=3）

| 分组 | IOD/待测面积 均值±SD | 相对对照 |
|---|---|---|
| 1.对照组 | 4.068 ± 1.787 | 1.00× |
| 2.模型组 | 13.636 ± 1.351 | 3.35× |
| 3.治疗组 | 7.351 ± 3.621 | 1.81× |

单因素 ANOVA **P = 0.0084**，三组有显著差异。

## 算法选择说明

`AutoThresholder` 的 16 种算法全跑了（见 Excel「算法对比」页）：

- **Default / IJ_IsoData** → 3.35 倍，P=0.0084 ← 主表采用，ImageJ 默认算法
- **Otsu** → 3.23 倍，P=0.0102 ← 文献最常用，作对照页
- Intermodes / MaxEntropy / Minimum / Shanbhag 的阈值跑到 127~254，只圈到极亮核，倍数虚高到 15~27 倍，是退化解，不能用

不同算法算出的绝对面积不同，但「模型组 > 治疗组 > 对照组」这个顺序 16 种算法全部一致。

## 文件

| 文件 | 说明 |
|---|---|
| `荧光组化_ImageJ定量结果.xlsx` | 主交付：测量结果 / 分组汇总 / Otsu对照 / 算法对比 / 操作步骤 |
| `ImageJ批处理.ijm` | 在你的 ImageJ 里直接 Ctrl+R 就能重跑同一套流程 |
| `原始结果/all_algo.csv` | 9 图 × 18 种算法的全部原始输出 |
| `src/IJMulti.java` | 批处理源码（调 ij.jar） |

## 怎么核对

在 ImageJ 里打开任意一张 `*-M.jpeg`，按 6 步操作（Open → Split Channels → 8-bit →
Auto Threshold 选 Default → Set Measurements 勾 Area 和 Integrated density → Measure），
Results 表里的 Area 和 IntDen 会和 Excel 里那一行完全对得上。
