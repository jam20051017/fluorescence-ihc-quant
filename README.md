# ImageJ 定量工具（两套）

[![License: MIT](https://img.shields.io/badge/License-MIT-2ea44f.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-8%2B-ed8b00.svg?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![ImageJ](https://img.shields.io/badge/Algorithm-ImageJ-e97a1c.svg)](https://imagej.net/)

> **EN:** Two ImageJ-based quantification packages (immunofluorescence and IHC) sharing one shell, with batch macros, workflows and result templates.

同一套外壳、同一个 ImageJ 内核，按成像方式分成两个独立交付包。**算法全部调用 ImageJ，没有任何自研阈值或测量逻辑。**

| | 荧光定量 | 免疫组化定量 |
|---|---|---|
| 交付包 | `荧光定量工具.zip`（32 MB） | `免疫组化定量工具.zip`（32 MB） |
| 源码 | `工具/` | `组化工具/` |
| 适用图像 | 荧光切片：暗背景、亮信号（`-M` 合并图 / `-R` 红通道） | IHC 明场切片：亮背景、棕色 DAB 沉淀 |
| 取通道 | `Split Channels → Red` | `Split Channels → Blue`（DAB 在蓝通道最暗） |
| 关键差异 | 暗背景，直接阈值 | 再加 `Edit > Invert`，把暗阳性转成亮对象 |
| IOD 口径 | 阳性区灰度积分 `Σv` | 反相图积分 `Σ(255 − v)`，染色越深值越大 |
| 导出模板 | `数据.xlsx`（表头带前导空格，第 1 行） | `组化数据.xlsx`（`A1=IHC`，表头第 2 行，数据第 3 行起） |
| 端口 | 8765（占用自动 +1） | 8775（占用自动 +1） |

两个包都内置精简 Java 21（`runtime/`），**对方解压双击 `启动.bat` 即可用，不需要装 Java、不联网**。

## 怎么用

1. 解压对应 zip
2. 双击 `启动.bat`，浏览器自动打开
3. 拖入实验文件夹，或粘贴本地路径 → 「扫描并出表」
4. 结果表里「阈值」一列可逐张改，改完自动重算
5. 「导出 Excel」→ 得到与原始模板同结构的数据表

一个子文件夹 = 一个分组；文件夹名含 正常/对照 → `1.对照组`，含 模型 → `2.模型组`，含 治疗 → `3.治疗组`。

## 源码与重新打包

```
工具/                     荧光版（Java 21 + jdk.httpserver + ij.jar，零第三方依赖）
├─ src/ToolApp.java       服务与测量核心
├─ src/Xlsx.java          极简 xlsx 生成器
├─ web/index.html         单页界面
├─ lib/ij.jar             ImageJ 内核
├─ classes/               编译产物
├─ pack.py                打发布包
└─ 启动.bat               开发模式启动

组化工具/                 免疫组化版，结构同上
├─ src/IHCTool.java       差异在取通道与 Invert
├─ src/Xlsx.java          多支持「表头行序号」参数
├─ web/index.html         配色与文案按组化调整
├─ make_test_images.py    生成模拟 IHC 图，用于链路自检
└─ pack.py
```

编译（Windows 路径的 `-cp` 才行，Git Bash 的 `/d/` 不认）：

```bash
javac -encoding UTF-8 --add-modules jdk.httpserver -cp "lib\ij.jar" -d classes src/ToolApp.java src/Xlsx.java
javac -encoding UTF-8 --add-modules jdk.httpserver -cp "lib\ij.jar" -d classes src/IHCTool.java src/Xlsx.java
```

打包依赖 `jlink` 生成 runtime：

```bash
jlink --add-modules java.base,java.desktop,jdk.httpserver --strip-debug \
      --no-header-files --no-man-pages --compress=zip-6 --output runtime
```

`java.desktop` 不能省，否则 ImageIO 读不了 JPEG。

## 目录说明

- `_src/` — 荧光原始素材与需求 doc
- `_archive/` — 第一版手工分析的过程产物（Table/Prism/报告）、旧 zip，仅存档

## 已知限制

- 只支持 Windows 64 位
- 自动阈值是全局阈值，同一张图里染色深浅跨度极大时，需手动调该张的阈值
- IHC 若苏木素复染过重，蓝核可能被计入阳性。此时改选 Green 通道，或在结果表里调高阈值


---

## ⭐ 支持这个项目

如果它帮你省下了时间，欢迎点个 **Star**，也欢迎提 Issue 或 PR —— 这能让更多需要它的人看到。

- License: [MIT](./LICENSE)
