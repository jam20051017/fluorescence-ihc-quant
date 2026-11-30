// ============================================================
//  荧光组化定量 —— ImageJ 批处理宏（全部使用 ImageJ 自带算法）
//
//  用法：ImageJ → Plugins → Macros → Edit... 打开本文件 → Ctrl+R
//
//  逐张等价于手工执行：
//    1. File > Open                            打开图片
//    2. Image > Color > Split Channels          取 Red 通道（彩色图）
//    3. Image > Type > 8-bit                    转 8 位灰度
//    4. Image > Adjust > Auto Threshold         Method = Default（ImageJ 默认算法）
//    5. Analyze > Set Measurements              Area / Mean / Integrated density / Limit to threshold
//    6. Analyze > Measure                       得到 Area 与 IntDen
//
//  Results 列：Area = 阳性面积(px)，IntDen = 阳性光累计密度值 IOD
//  ============================================================

run("Set Measurements...", "area mean min integrated limit display decimal=4");
setOption("BlackBackground", true);          // Threshold 对话框的 Dark background

dir = getDirectory("请选择图片所在文件夹");
list = getFileList(dir);

n = 0;
for (i = 0; i < list.length; i++) {
    f = list[i];
    if (!(endsWith(f, ".jpeg") || endsWith(f, ".jpg") || endsWith(f, ".tif") || endsWith(f, ".tiff")))
        continue;

    open(dir + f);

    // 彩色合并图：Split Channels 得到 3 个窗口，第 2 个是 Red
    if (bitDepth() == 24) {
        run("Split Channels");
        selectImage(2);
    }
    run("8-bit");

    // Image > Adjust > Auto Threshold → Default（与交付表格同一算法）
    setAutoThreshold("Default dark");
    run("Measure");                          // Analyze > Measure
    close("*");
    n++;
}
if (n > 0) saveAs("Results", dir + "ImageJ_Results.csv");
print("已处理 " + n + " 张，结果见 Results 窗口，并保存为 ImageJ_Results.csv");
