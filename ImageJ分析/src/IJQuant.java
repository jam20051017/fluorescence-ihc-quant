import ij.*;
import ij.process.*;
import ij.measure.*;
import ij.plugin.filter.*;
import ij.io.FileSaver;

import java.io.*;
import java.util.*;

/**
 * 荧光组化定量 —— 严格按 ImageJ 菜单操作顺序实现。
 *
 * 等价操作链（每一步都调用 ImageJ 原生类，不做自研像素运算）：
 *   1. File > Open                        IJ.openImage()
 *   2. Image > Color > Split Channels     ColorProcessor.getChannel(1)  ← 取 Red 阳性通道
 *   3. Image > Type > 8-bit               ImageProcessor.convertToByte(true)
 *   4. Image > Adjust > Threshold         ip.threshold(t)  /  ip.setAutoThreshold("Otsu")
 *   5. Analyze > Set Measurements         Measurements.AREA | MEAN | MIN_MAX | INTEGRATED_DENSITY | AREA_FRACTION
 *   6. Analyze > Measure                  ImageStatistics(LIMIT=ip)
 *   7. Analyze > Tools > ROI Manager      （整图计为一条 ROI：Area = width × height）
 *
 * 输出：每张图一行，字段名与 ImageJ Results 表一致。
 */
public class IJQuant {

    static final String[] GROUPS = {"1.对照组", "2.模型组", "3.治疗组"};
    static final String[] FOLDERS = {"1.正常", "2.模型", "3.治疗"};

    static String esc(String s) {
        return s == null ? "" : s.replace("\"", "\"\"");
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");

        String srcDir = args.length > 0 ? args[0] : ".";
        String outCsv = args.length > 1 ? args[1] : "imagej_results.csv";
        int thr = args.length > 2 ? Integer.parseInt(args[2]) : 25;   // 固定阈值，等价 Threshold 滑块
        String mode = args.length > 3 ? args[3] : "R";                // R = 用 R 通道文件；M = 合并图拆通道

        PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(outCsv), "UTF-8"));
        pw.println("分组,样本,图片,通道来源,Threshold,阳性面积Area(px),Mean,Min,Max,"
                + "IntegratedDensity(IOD),%Area(占全图),样本待测面积Area(px),IOD/待测面积,Otsu参考阈值");

        for (int g = 0; g < GROUPS.length; g++) {
            File dir = new File(srcDir, FOLDERS[g]);
            File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith("-r.jpeg")
                    || n.toLowerCase().endsWith("-m.jpeg"));
            if (files == null) { System.err.println("目录不存在: " + dir); continue; }
            Arrays.sort(files, Comparator.comparing(File::getName));

            for (File f : files) {
                String name = f.getName().toLowerCase();
                boolean isRed = name.endsWith("-r.jpeg");
                boolean isMerged = name.endsWith("-m.jpeg");
                if ("R".equals(mode) && !isRed) continue;
                if ("M".equals(mode) && !isMerged) continue;

                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp == null) { System.err.println("打不开: " + f); continue; }

                // 2. Image > Color > Split Channels → 取 Red
                ImageProcessor src;
                if (imp.getType() == ImagePlus.COLOR_RGB) {
                    ColorProcessor cp = (ColorProcessor) imp.getProcessor();
                    byte[] red = cp.getChannel(1);           // 1=Red, 2=Green, 3=Blue
                    src = new ByteProcessor(imp.getWidth(), imp.getHeight(), red, null);
                } else {
                    src = imp.getProcessor();
                }

                // 3. Image > Type > 8-bit
                ImageProcessor ip = src.convertToByte(true);

                // 4. Image > Adjust > Threshold（固定阈值，等价把滑块拖到 thr）
                ip.setThreshold(thr, 255, ImageProcessor.NO_LUT_UPDATE);

                // 4b. Threshold 窗口里的 Create Selection：把阈值区变成选区
                ij.gui.Roi roi = new ThresholdToSelection().convert(ip);

                // 5. Analyze > Set Measurements + 6. Analyze > Measure
                int opts = Measurements.AREA | Measurements.MEAN | Measurements.MIN_MAX
                        | Measurements.INTEGRATED_DENSITY | Measurements.AREA_FRACTION;
                ImageStatistics st = null;
                if (roi != null) {
                    ip.setRoi(roi);
                    st = ImageStatistics.getStatistics(ip, opts, null);
                    ip.resetRoi();
                }
                double area = st != null ? st.pixelCount : 0;
                double mean = st != null ? st.mean : 0;
                double vmin = st != null ? st.min : 0;
                double vmax = st != null ? st.max : 0;
                double intDen = area * mean;
                double wholeArea0 = (double) ip.getWidth() * ip.getHeight();
                double areaFrac = area / wholeArea0 * 100.0;   // 占整图百分比

                // Otsu 参考阈值（ImageJ Auto Threshold 内置算法）
                ImageProcessor ot = ip.duplicate();
                ot.setAutoThreshold("Otsu", true, ImageProcessor.NO_LUT_UPDATE);
                double otsu = ot.getMinThreshold();

                double wholeArea = (double) ip.getWidth() * ip.getHeight();

                pw.printf(Locale.US, "%s,%s,%s,%s,%d,%d,%.2f,%.0f,%.0f,%.1f,%.4f,%.0f,%.6f,%.0f%n",
                        GROUPS[g],
                        f.getName().replace("-400-R.jpeg", "").replace("-400-M.jpeg", ""),
                        f.getName(),
                        "M".equals(mode) ? "合并图拆Red通道" : "R(红通道)文件",
                        thr,
                        (long) area,
                        mean,
                        vmin,
                        vmax,
                        intDen,
                        areaFrac,
                        wholeArea,
                        intDen / wholeArea,
                        otsu);

                imp.flush();
            }
        }
        pw.close();
        System.out.println("done -> " + outCsv);
    }
}
